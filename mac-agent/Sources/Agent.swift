import SwiftUI
import Network
import Security
import ServiceManagement
import CoreImage.CIFilterBuiltins

final class Peer {
    let connection:NWConnection
    let nonce = UUID().uuidString
    var gate = RequestGate()
    var key = ""
    var ready = false
    var sending = false
    var padUntil=0.0
    init(_ connection:NWConnection) {self.connection=connection}
    func send(_ message:Packet, done:(()->Void)?=nil) {
        var body=message
        body["v"]=1
        guard let data=try? JSONSerialization.data(withJSONObject:body) else {return}
        let meta=NWProtocolWebSocket.Metadata(opcode:.text)
        let context=NWConnection.ContentContext(identifier:"panel",metadata:[meta])
        connection.send(content:data,contentContext:context,isComplete:true,completion:.contentProcessed { _ in done?() })
    }
}

final class Agent:ObservableObject {
    @Published var status="공유 꺼짐"
    @Published var lan=false
    @Published var running=false
    @Published var pending=""
    @Published var invitation=""
    @Published var paired:String
    private let ephemeral:Bool
    let remote=RemoteInput()
    let usb=USBBridge()
    private let usage=UsageMeter()
    @Published var grants=Set<String>() {
        didSet { if !grants.contains("ai") {usage.clear()} }
    }
    @Published var address=""
    @Published var controls=Controls()
    private var listener:NWListener?
    private var peers=[Peer]()
    private var candidate:Peer?
    private var connected:Peer?
    private var pin=""
    private var timer:Timer?
    private var sequence=0
    private var interval=1
    private var nextSample=0.0
    private var addressCheck=0.0
    private var meter=Meter()
    private var observers=[NSObjectProtocol]()
    private var awake=true
    private var locked=false
    private var generation=UUID()
    private var inviteEnd=Date.distantPast
    private var online:String { lan ? "Wi-Fi 공유 중" : "USB 전용 · 연결 대기" }

    init(ephemeral:Bool=false) {
        self.ephemeral=ephemeral
        paired=ephemeral ? "" : UserDefaults.standard.string(forKey:"device") ?? ""
        let center=NSWorkspace.shared.notificationCenter
        for (event,active) in [(NSWorkspace.willSleepNotification,false),(NSWorkspace.didWakeNotification,true)] {
            observers.append(center.addObserver(forName:event,object:nil,queue:.main) { [weak self] _ in
                guard let self else {return}
                self.awake=active
                self.remote.attach(active && !self.locked && self.connected != nil)
                if !active,let peer=self.connected {peer.send(["type":"sleep","session":peer.nonce])}
                else {self.meter=Meter();self.nextSample=0;self.addressCheck=0;self.tick()}
            })
        }
        for (event,value) in [("com.apple.screenIsLocked",true),("com.apple.screenIsUnlocked",false)] {
            observers.append(DistributedNotificationCenter.default().addObserver(forName:NSNotification.Name(event),object:nil,queue:.main) { [weak self] _ in
                self?.locked=value
                self?.remote.attach(!value && self?.connected != nil)
                if value {self?.reject();self?.grants.removeAll()}
            })
        }
    }

    func start() {
        guard !running else {return}
        if !ephemeral {UserDefaults.standard.set(lan,forKey:"lastLAN")}
        running=true
        status="보안 연결 준비 중"
        let token=UUID()
        generation=token
        DispatchQueue.global(qos:.userInitiated).async {
            let id=try? AgentIdentity(temporary:self.ephemeral)
            DispatchQueue.main.async {
                guard self.generation==token else {return}
                do {
                    guard let id else {throw AgentIdentity.Failure.credential}
                    self.pin=id.pin
                    let server=try Self.server(id,lan:self.lan)
                    self.listener=server
                    server.newConnectionHandler={ [weak self,weak server] c in
                        guard let self,let server,self.listener===server,self.peers.count<6 else {c.cancel();return}
                        self.attach(Peer(c))
                    }
                    server.stateUpdateHandler={ [weak self,weak server] state in
                        guard let self,let server,self.listener===server else {return}
                        switch state {
                        case .ready:
                            self.status=self.online
                            self.address=self.lan ? Meter.address() : "127.0.0.1"
                        case .failed: self.stop(); self.status="공유 실패 · 포트와 네트워크 확인"
                        default:break
                        }
                    }
                    server.start(queue:.main)
                    self.timer=Timer.scheduledTimer(withTimeInterval:1,repeats:true){[weak self] _ in autoreleasepool { self?.tick() }}
                } catch {self.stop();self.status="시작 실패 · 키체인 또는 포트 확인"}
            }
        }
    }

    static func server(_ id:AgentIdentity,lan:Bool) throws -> NWListener {
        let tls=NWProtocolTLS.Options()
        guard let identity=sec_identity_create(id.identity) else {throw AgentIdentity.Failure.invalid}
        sec_protocol_options_set_local_identity(tls.securityProtocolOptions,identity)
        sec_protocol_options_set_min_tls_protocol_version(tls.securityProtocolOptions,.TLSv12)
        let tcp=NWProtocolTCP.Options()
        tcp.noDelay=true
        let params=NWParameters(tls:tls,tcp:tcp)
        if lan {params.serviceClass = .responsiveData}
        let ws=NWProtocolWebSocket.Options()
        ws.autoReplyPing=true
        ws.maximumMessageSize=4096
        params.defaultProtocolStack.applicationProtocols.insert(ws,at:0)
        if !lan {params.requiredInterfaceType = .loopback}
        let l=try NWListener(using:params,on:NWEndpoint.Port(rawValue:Wire.port)!)
        if lan {l.service=NWListener.Service(name:"Coredoit Panel "+String(id.pin.prefix(12)),type:"_coredoit._tcp")}
        return l
    }

    func stop(){
        usb.reset()
        remote.attach(false)
        generation=UUID()
        timer?.invalidate()
        listener?.cancel()
        listener=nil
        for p in peers {p.connection.cancel()}
        peers=[]
        connected=nil
        reject()
        controls.clear()
        grants.removeAll()
        running=false
        address=""
        status="공유 꺼짐"
    }

    func invite(){
        guard running, paired.isEmpty, !locked else {return}
        invitation=UUID().uuidString
        inviteEnd=Date().addingTimeInterval(120)
    }
    var qr:NSImage? {
        guard !invitation.isEmpty,!address.isEmpty else {return nil}
        let f=CIFilter.qrCodeGenerator()
        f.message=Data("panel1|\(address)|\(pin)|\(invitation)".utf8)
        guard let ci=f.outputImage?.transformed(by:.init(scaleX:4,y:4)) else {return nil}
        return NSImage(cgImage:CIContext().createCGImage(ci,from:ci.extent)!,size:NSSize(width:172,height:172))
    }
    func reject(){
        invitation=""
        pending=""
        if let p=candidate {p.connection.cancel()}
        candidate=nil
    }
    func approve(){
        guard let p=candidate, !locked, inviteEnd>Date(), paired.isEmpty else {reject();return}
        paired=p.key
        if !ephemeral {UserDefaults.standard.set(paired,forKey:"device")}
        candidate=nil
        pending=""
        invitation=""
        permit(p)
    }
    func revoke(){
        if !ephemeral {usb.select("")}
        paired=""
        if !ephemeral {UserDefaults.standard.removeObject(forKey:"resumeSharing")}
        if !ephemeral {UserDefaults.standard.removeObject(forKey:"device")}
        stop()
    }
    private func permit(_ p:Peer){
        connected?.connection.cancel()
        connected=p
        remote.attach(!ephemeral && !locked && awake)
        meter=Meter()
        interval=1
        nextSample=0
        sequence=0
        status="태블릿 연결됨"
        p.ready=true
        p.send(["type":"ready","session":p.nonce,"adaptive":true,"remoteInput":true,"extendedKeys":true])
        tick()
    }
    private func attach(_ p:Peer) {
        peers.append(p)
        let c=p.connection
        c.stateUpdateHandler={ [weak self,weak p] state in
            guard let self,let p else {return}
            switch state {
            case .ready:
                p.send(["type":"hello","nonce":p.nonce])
                self.receive(p)
            case .failed,.cancelled:
                self.peers.removeAll{$0===p}
                if self.connected===p {self.remote.attach(false);self.connected=nil;self.usage.clear();self.status=self.online;self.controls.clear()}
                if self.candidate===p {self.reject()}
            default:break
            }
        }
        c.start(queue:.main)
        DispatchQueue.main.asyncAfter(deadline:.now()+120){[weak p] in
            if let p,!p.ready {p.connection.cancel()}
        }
    }
    private func receive(_ p:Peer){
        p.connection.receiveMessage { [weak self,weak p] data,context,_,error in
            guard let self,let p else {return}
            if error == nil,let meta=context?.protocolMetadata(definition:NWProtocolWebSocket.definition) as? NWProtocolWebSocket.Metadata,
               meta.opcode == .ping || meta.opcode == .pong {
                self.receive(p)
                return
            }
            guard self.running,error==nil,let data, let packet=Wire.decode(data),
                  self.handle(packet,p) else {
                // Do not wait for the asynchronous cancellation callback to release a drag.
                if self.connected===p { self.remote.attach(false) }
                p.connection.cancel()
                return
            }
            self.receive(p)
        }
    }
    private func handle(_ m:Packet,_ p:Peer)->Bool {
        if !p.ready {
            guard p.key.isEmpty,m["type"] as? String=="auth",let key=m["key"] as? String,
                  let signature=m["signature"] as? String else {return false}
            let proof=Wire.proof(pin,p.nonce,key)
            guard Wire.matches(proof,signature:signature,key:key) else {return false}
            p.key=key
            if paired==key {permit(p);return true}
            guard paired.isEmpty,!locked,candidate==nil,
                  Wire.validInvite(m["ticket"] as? String,expected:invitation,deadline:inviteEnd) else {return false}
            candidate=p
            pending=String(Wire.hash(proof).prefix(12)).uppercased()
            p.send(["type":"pending"])
            return true
        }
        guard connected===p,paired==p.key,m["session"] as? String==p.nonce else {return false}
        if m["type"] as? String=="input" {
            // Agent handling only. Queueing, network RTT and rendering are separate.
            let started = DispatchTime.now().uptimeNanoseconds
            let ok = !ephemeral && awake && !locked && remote.handle(m)
            let processingUs = (DispatchTime.now().uptimeNanoseconds - started) / 1_000
            p.send(["type":"inputAck","session":p.nonce,"epoch":m["epoch"] as? String ?? "",
                    "n":m["n"] as? Int ?? 0,"ok":ok,"processingUs":processingUs])
            return true
        }
        if m["type"] as? String=="probe" {
            guard let (token,seconds)=Wire.probe(m,session:p.nonce) else {return false}
            let active=m["padActive"] as? Bool == true
            if !active && p.padUntil>0 {nextSample=0}
            p.padUntil=active ? ProcessInfo.processInfo.systemUptime+20 : 0
            if interval != seconds {interval=seconds;nextSample=0}
            p.send(["type":"echo","token":token,"session":p.nonce])
            return true
        }
        guard m["type"] as? String=="command",
              let id=m["id"] as? Int,let action=m["action"] as? String else {return false}
        guard !ephemeral else {return false}
        let allowed=Set(controls.actions(grants).compactMap{$0["id"]})
        let valid=p.gate.accept(m,session:p.nonce,allowed:allowed)
        let confirmed = !["sleep","lock"].contains(action) || m["confirmed"] as? Bool == true
        let ok=valid && confirmed && awake && !locked && controls.run(action,value:m["value"] as? Int)
        p.send(["type":"result","id":id,"ok":ok])
        return true
    }

    private func tick(){
        if running && awake && !locked && !ephemeral {usb.poll()}
        remote.refresh()
        if !invitation.isEmpty && inviteEnd<=Date() {reject()}
        let uptime=ProcessInfo.processInfo.systemUptime
        if lan && uptime>=addressCheck {
            addressCheck=uptime+15
            let current=Meter.address()
            if current != address {address=current}
        }
        guard let p=connected,!p.sending,awake else {return}
        let now=ProcessInfo.processInfo.systemUptime
        let pad=p.padUntil>now && !locked && !ephemeral
        if now+0.2<nextSample && !locked {
            if pad {
                p.sending=true
                p.send(["type":"inputState","session":p.nonce,"remote":remote.info]){[weak p] in p?.sending=false}
            }
            return
        }
        nextSample=now+Double(pad ? max(interval,3) : interval)
        sequence+=1
        var m=meter.snapshot(sequence:sequence,apps:grants.contains("appsInfo") && !locked)
        m["type"]="sample"
        m["session"]=p.nonce
        m["seq"]=sequence
        m["time"]=Int(Date().timeIntervalSince1970*1000)
        if !locked && !ephemeral {m["remote"]=remote.info}
        if !locked && !ephemeral && grants.contains("ai") {m["ai"]=usage.read()}
        let actions=locked ? [] : controls.actions(grants)
        m["actions"]=actions
        if !locked {m["controlHints"]=Controls.hints(grants,actions:actions)}
        if !locked {controls.append(to:&m,grants:grants,seq:sequence)}
        // Bound images independently of the number of approved apps.
        for key in ["buttons","icons","art"] where m[key] != nil {
            if let data=try? JSONSerialization.data(withJSONObject:m),data.count>190*1024 {
                m.removeValue(forKey:key)
                if key=="buttons" {controls.resendButtons()}
            }
        }
        p.sending=true
        p.send(m){[weak p] in p?.sending=false}
    }
}
