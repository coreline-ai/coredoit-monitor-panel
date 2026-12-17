import AppKit
import Carbon
import ApplicationServices

// Main queue only. A device must be paired, connected, and separately granted.
final class RemoteInput:ObservableObject {
    @Published private(set) var connected=false
    @Published private(set) var pointer=false
    @Published private(set) var keyboard=false
    @Published private(set) var trusted=false
    private var gate=InputGate()
    private var watchdog:Timer?
    private var last=0.0
    private var dragUp:CGEvent?
    var dragging:Bool {dragUp != nil}
    private let permission:()->Bool
    private let post:(CGEvent)->Void
    private let location:()->CGPoint?
    init(permission:@escaping ()->Bool={AXIsProcessTrusted()},
         post:@escaping (CGEvent)->Void={$0.post(tap:.cghidEventTap)},
         location:@escaping ()->CGPoint?={CGEvent(source:nil)?.location}) {
        self.permission=permission
        self.post=post
        self.location=location
        refresh()
    }
    var info:Packet {
        var state:Packet=["trusted":trusted,"pointer":pointer,"keyboard":keyboard,"epoch":gate.epoch]
        guard keyboard && connected && trusted else {return state}
        state["capsLock"]=NSEvent.modifierFlags.contains(.capsLock)
        if let source=TISCopyCurrentKeyboardInputSource()?.takeRetainedValue(),
           let raw=TISGetInputSourceProperty(source,kTISPropertyInputSourceLanguages),
           let language=(Unmanaged<CFArray>.fromOpaque(raw).takeUnretainedValue() as? [String])?.first,
           let code=language.split(separator:"-").first, (2...3).contains(code.count),
           code.allSatisfy({$0.isASCII && $0.isLetter}) {
            state["language"]=code.uppercased()
        }
        return state
    }
    func refresh(){
        let ok=permission()
        if !ok && (pointer || keyboard) {stop()}
        if trusted != ok {trusted=ok}
    }
    func attach(_ active:Bool){
        stop()
        connected=active
        refresh()
    }
    func grant(mouse:Bool,keys:Bool){
        release()
        gate=InputGate()
        refresh()
        pointer=mouse && connected && trusted
        keyboard=keys && connected && trusted
    }
    func stop(){
        release()
        pointer=false
        keyboard=false
        gate=InputGate()
    }
    func release(){
        watchdog?.invalidate()
        watchdog=nil
        guard let up=dragUp else {return}
        dragUp=nil
        if let current=location() {up.location=current}
        up.timestamp=DispatchTime.now().uptimeNanoseconds
        post(up)
    }
    func handle(_ m:Packet)->Bool {
        refresh()
        let now=ProcessInfo.processInfo.systemUptime
        guard connected,m["epoch"] as? String==gate.epoch else {return false}
        // A delayed timer must not let a late keep-alive revive an expired drag.
        if dragging && now-last>1.5 {stop();return false}
        guard gate.accept(m,now:now),let op=m["op"] as? String else {stop();return false}
        if op=="measure" {return true}
        guard trusted else {return false}
        if op=="stop" {stop();return true}
        if op=="release" {release();return true}
        let accepted = op=="keep" ? dragging : execute(op,m)
        if accepted && dragging {last=now}
        return accepted
    }
    private static let keys:[String:CGKeyCode]=[
        "1":18,"2":19,"3":20,"4":21,"6":22,"5":23,"9":25,"7":26,"8":28,"0":29,
        "'":39,";":41,"\\":42,",":43,"/":44,".":47,"`":50,
        "A":0,"S":1,"D":2,"F":3,"H":4,"G":5,"Z":6,"X":7,"C":8,"V":9,"B":11,"Q":12,"W":13,"E":14,"R":15,
        "Y":16,"T":17,"=":24,"-":27,"O":31,"U":32,"[":33,"I":34,"P":35,"Enter":36,"L":37,"J":38,
        "]":30,"K":40,"N":45,"M":46,"Tab":48,"Space":49,"Backspace":51,"Esc":53,"Home":115,"End":119,
        "PageUp":116,"PageDown":121,"Delete":117,"Left":123,"Right":124,"Down":125,"Up":126,
        "F1":122,"F2":120,"F3":99,"F4":118,"F5":96,"F6":97,"F7":98,"F8":100,"F9":101,"F10":109,"F11":103,"F12":111
    ]
    private func execute(_ op:String,_ m:Packet)->Bool {
        if op=="key" {
            guard keyboard,!dragging,let code=m["code"] as? String,let key=Self.keys[code],
                  let mods=m["mods"] as? Int,(0...15).contains(mods),
                  let down=CGEvent(keyboardEventSource:nil,virtualKey:key,keyDown:true),
                  let up=CGEvent(keyboardEventSource:nil,virtualKey:key,keyDown:false) else {return false}
            var flags=CGEventFlags()
            for (bit,flag) in [CGEventFlags.maskCommand,.maskAlternate,.maskControl,.maskShift].enumerated()
                where mods & (1<<bit) != 0 {flags.insert(flag)}
            down.flags=flags
            up.flags=[]
            post(down)
            post(up)
            return true
        }
        if op=="text" {
            guard keyboard,!dragging,let value=m["text"] as? String else {return false}
            return typeText(value)
        }
        guard pointer else {return false}
        switch op {
        case "drag":
            guard let down=m["down"] as? Bool else {return false}
            if !down {release();return true}
            // Reserve the release event before posting down. Cursor lookup can fail on disconnect.
            guard !dragging,let pos=location(),
                  let start=button(true,0,1,pos),let end=button(false,0,1,pos) else {return false}
            dragUp=end
            post(start)
            let timer=Timer(timeInterval:0.25,repeats:true){[weak self] _ in
                guard let self else {return}
                self.refresh()
                if self.dragging && ProcessInfo.processInfo.systemUptime-self.last>1.5 {self.stop()}
            }
            watchdog=timer
            RunLoop.main.add(timer,forMode:.common)
            return true
        case "scroll":
            guard !dragging,let x=m["x"] as? Int,let y=m["y"] as? Int,
                  (-4096...4096).contains(x),(-4096...4096).contains(y),
                  let event=CGEvent(scrollWheelEvent2Source:nil,units:.pixel,wheelCount:2,
                                    wheel1:Int32(y),wheel2:Int32(x),wheel3:0) else {return false}
            post(event)
            return true
        case "move":
            guard let dx=m["x"] as? Int,let dy=m["y"] as? Int,
                  (-4096...4096).contains(dx),(-4096...4096).contains(dy) else {return false}
            guard let pos=location() else {return false}
            let target=CGPoint(x:pos.x+CGFloat(dx),y:pos.y+CGFloat(dy))
            let kind:CGEventType=dragging ? .leftMouseDragged : .mouseMoved
            guard let event=CGEvent(mouseEventSource:nil,mouseType:kind,mouseCursorPosition:target,mouseButton:.left) else {return false}
            event.setIntegerValueField(.mouseEventDeltaX,value:Int64(dx))
            event.setIntegerValueField(.mouseEventDeltaY,value:Int64(dy))
            dragUp?.location=target
            post(event)
            return true
        case "click":
            guard !dragging,let pos=location(),let id=m["button"] as? Int,(0...2).contains(id),
                  let count=m["count"] as? Int,(1...2).contains(count) else {return false}
            for i in 1...count {
                guard let down=button(true,id,i,pos),let up=button(false,id,i,pos) else {return false}
                post(down)
                post(up)
            }
            return true
        default:return false
        }
    }
    private func button(_ down:Bool,_ id:Int,_ count:Int,_ pos:CGPoint)->CGEvent? {
        let kinds:[CGEventType]=down ? [.leftMouseDown,.rightMouseDown,.otherMouseDown] : [.leftMouseUp,.rightMouseUp,.otherMouseUp]
        let buttons:[CGMouseButton]=[.left,.right,.center]
        guard let event=CGEvent(mouseEventSource:nil,mouseType:kinds[id],mouseCursorPosition:pos,mouseButton:buttons[id]) else {return nil}
        event.setIntegerValueField(.mouseEventClickState,value:Int64(count))
        return event
    }
    // Preserve composed characters and never use the Mac clipboard.
    private func typeText(_ value:String)->Bool {
        guard !value.isEmpty,value.utf8.count<=768,
              value.unicodeScalars.allSatisfy({$0.value>=32 || $0=="\n" || $0=="\t"}),
              value.allSatisfy({$0.utf16.count<=20}) else {return false}
        var parts=[[UInt16]](),units=[UInt16]()
        for character in value {
            if units.count+character.utf16.count>20 {parts.append(units);units=[]}
            units.append(contentsOf:character.utf16)
        }
        if !units.isEmpty {parts.append(units)}
        for part in parts {
            guard let down=CGEvent(keyboardEventSource:nil,virtualKey:0,keyDown:true),
                  let up=CGEvent(keyboardEventSource:nil,virtualKey:0,keyDown:false) else {return false}
            down.flags=[]
            up.flags=[]
            down.keyboardSetUnicodeString(stringLength:part.count,unicodeString:part)
            up.keyboardSetUnicodeString(stringLength:part.count,unicodeString:part)
            post(down)
            post(up)
        }
        return true
    }
}
