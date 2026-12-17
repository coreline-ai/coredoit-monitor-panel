import AppKit
import CoreGraphics
import Foundation
import CryptoKit

let sample = try Data(contentsOf:URL(fileURLWithPath:"protocol/sample.json"))
let decoded = Wire.decode(sample)!
precondition(decoded["cpu"] as? Int == 42 && decoded["gpu"] == nil)
precondition(Wire.decode(Data("{\"v\":2,\"type\":\"sample\"}".utf8)) == nil)
let signer = P256.Signing.PrivateKey()
let key = signer.publicKey.x963Representation.base64EncodedString()
let data = Wire.proof("pin","nonce",key)
let signature = try signer.signature(for:data).derRepresentation.base64EncodedString()
precondition(Wire.matches(data,signature:signature,key:key))
precondition(!Wire.matches(Wire.proof("other","nonce",key),signature:signature,key:key))
var gate = RequestGate()
let act:Packet = ["id":1,"session":"s","action":"next"]
precondition(!gate.accept(act,session:"x",allowed:["next"]))
precondition(!gate.accept(act,session:"s",allowed:[]))
precondition(!gate.accept(act,session:"s",allowed:["next"]))
precondition(gate.accept(["id":2,"session":"s","action":"next"],session:"s",allowed:["next"]))
print("Wire and command checks passed")

let temporary = try AgentIdentity(temporary:true)
let replacement = try AgentIdentity(temporary:true)
precondition(temporary.pin.count==64 && temporary.pin != replacement.pin)
let meter=Meter()
let first=meter.snapshot(sequence:1,apps:false)
precondition(first["apps"]==nil && first["cpu"]==nil)
Thread.sleep(forTimeInterval:1)
let second=meter.snapshot(sequence:2,apps:false)
precondition((0...100).contains(second["ram"] as? Int ?? -1))
precondition((0...100).contains(second["cpu"] as? Int ?? -1))
precondition(JSONSerialization.isValidJSONObject(second))
let controls=Controls()
precondition(controls.actions([]).isEmpty)
precondition(!controls.run("unknown",value:nil))
precondition(!controls.run("volume",value:101))
precondition(!controls.run("app:unregistered.example",value:nil))
let disks=second["volumes"] as? [Packet] ?? []
print("CPU groups",second["performance"] ?? "-",second["efficiency"] ?? "-","GPU",second["gpu"] ?? "-",second["gpuLoad"] ?? "-","volumes",disks.count,"IO",disks.filter{$0["read"] != nil}.count)
for disk in disks {
    precondition((disk["read"] as? Int ?? 0)>=0 && (disk["write"] as? Int ?? 0)>=0)
}
precondition(second["icons"]==nil)
let bytes=try JSONSerialization.data(withJSONObject:second)
precondition(bytes.count<192*1024)
print("Identity, live measurement and deny-by-default controls passed")

let deadline=Date(timeIntervalSince1970:120)
precondition(Wire.validInvite("ticket",expected:"ticket",deadline:deadline,now:deadline.addingTimeInterval(-1)))
precondition(!Wire.validInvite("ticket",expected:"ticket",deadline:deadline,now:deadline))
precondition(!Wire.validInvite("other",expected:"ticket",deadline:deadline,now:deadline.addingTimeInterval(-1)))
precondition(!Wire.validInvite(nil,expected:"",deadline:deadline,now:deadline.addingTimeInterval(-1)))
for interval in [0,1,2,3,4,5,6] {
    let probe:Packet=["session":"current","token":501,"type":"probe","interval":interval]
    precondition((Wire.probe(probe,session:"current") != nil)==[1,3,5].contains(interval))
    precondition(Wire.probe(probe,session:"previous")==nil)
}
let transient=Agent(ephemeral:true)
transient.paired="test"
transient.grants=["launch"]
transient.revoke()
precondition(transient.paired.isEmpty && transient.grants.isEmpty && !transient.running)
print("Invitation deadline, adaptive interval, session binding and revocation passed")

let pad=Controls.padGrants
precondition(pad.isDisjoint(with:["appsInfo","track","ai"]))
precondition(Controls.hints(pad,actions:[]).count==6)
precondition(Controls.hints(pad,actions:["volume","output:2","light","app:test","forward","mission","lock"].map{["id":$0]}).isEmpty)
precondition(Controls().actions(["sleep"]).compactMap{$0["id"]}==["sleep"])
print("Control grants and unsupported device hints passed")

var gate6=InputGate()
let epoch=gate6.epoch
func packet6(_ n:Int)->Packet {["epoch":epoch,"n":n]}
precondition(!gate6.accept(packet6(2),now:10))
precondition(gate6.accept(packet6(1),now:10))
precondition(!gate6.accept(packet6(1),now:10))
for n in 2...150 {precondition(gate6.accept(packet6(n),now:10))}
precondition(!gate6.accept(packet6(151),now:10))
precondition(gate6.accept(packet6(151),now:11))
gate6=InputGate()
precondition(!gate6.accept(packet6(1),now:12))
precondition(Wire.decode(Data(repeating:0,count:4097))==nil)
print("Input sequence, rate, size and fresh grants passed")
var axAllowed=false
var posted=[CGEvent]()
var testCursor:CGPoint?=CGPoint(x:100,y:100)
let input=RemoteInput(permission:{axAllowed},post:{posted.append($0)},location:{testCursor})
input.attach(true)
input.grant(mouse:true,keys:true)
precondition(!input.pointer && !input.keyboard)
axAllowed=true
input.grant(mouse:true,keys:true)
precondition(input.pointer && input.keyboard)
axAllowed=false
input.refresh()
precondition(!input.pointer && !input.keyboard)
axAllowed=true
input.grant(mouse:true,keys:true)
input.attach(true)
precondition(!input.pointer && !input.keyboard && posted.isEmpty)
print("Separate permissions, revocation and reconnect passed")
var index6=0
func grant6(_ mouse:Bool,_ keys:Bool) {index6=0;input.grant(mouse:mouse,keys:keys)}
func send6(_ op:String,_ args:Packet=[:])->Bool {
    index6+=1
    return input.handle(args.merging(["op":op,"epoch":input.info["epoch"]!,"n":index6]){_,b in b})
}
grant6(true,false)
precondition(send6("move",["x":-110,"y":40]))
precondition(posted.last?.location==CGPoint(x:-10,y:140))
precondition(!send6("move",["x":Int.min,"y":0]))
precondition(send6("click",["button":0,"count":2]) && posted.count==5)
precondition(posted.last?.getIntegerValueField(.mouseEventClickState)==2)
precondition(send6("click",["button":1,"count":1]) && posted.last?.type == .rightMouseUp)
precondition(send6("click",["button":2,"count":1]) && posted.last?.type == .otherMouseUp)
print("Movement and click event construction passed")
precondition(send6("scroll",["x":5,"y":-6]) && posted.last?.type == .scrollWheel)
precondition(send6("drag",["down":true]))
precondition(send6("move",["x":1,"y":4]) && posted.last?.type == .leftMouseDragged)
input.attach(false)
precondition(!input.dragging && posted.last?.type == .leftMouseUp)
input.attach(true)
grant6(true,false)
precondition(send6("drag",["down":true]))
RunLoop.main.run(until:Date().addingTimeInterval(2))
precondition(!input.dragging && !input.pointer && posted.last?.type == .leftMouseUp)
print("Scroll, drag disconnect and watchdog passed")
grant6(true,false)
precondition(!send6("text",["text":"blocked"]))
grant6(false,true)
posted=[]
let sentence6="한글 입력값 ABC 123 😊\n받침 수정과 👨‍👩‍👧‍👦"
precondition(send6("text",["text":sentence6]))
var output6=[UInt16]()
for event in posted where event.type == .keyDown {
    var buffer=[UInt16](repeating:0,count:20),length=0
    event.keyboardGetUnicodeString(maxStringLength:20,actualStringLength:&length,unicodeString:&buffer)
    output6.append(contentsOf:buffer.prefix(length))
}
precondition(String(decoding:output6,as:UTF16.self)==sentence6)
precondition(!send6("text",["text":String(repeating:"a",count:769)]))
precondition(!send6("text",["text":"\u{0}"]))
print("Unicode composition, text isolation and bounds passed")
posted=[]
precondition(send6("key",["code":"C","mods":1]))
precondition(posted.count==2 && posted[0].flags.contains(.maskCommand) && posted[1].flags.isEmpty)
for (code, expected) in [("0",29),("1",18),(";",41),("\\",42),("`",50),("/",44)] {
    posted=[]
    precondition(send6("key",["code":code,"mods":8]))
    precondition(posted.count==2 && posted[0].getIntegerValueField(.keyboardEventKeycode)==Int64(expected))
    precondition(posted[0].flags.contains(.maskShift) && posted[1].flags.isEmpty)
}
precondition(!send6("key",["code":"unknown","mods":0]) && !send6("key",["code":"A","mods":16]))
grant6(true,false)
precondition(!send6("key",["code":"C","mods":1]))
print("Key allowlist, modifier flags and release passed")
axAllowed=false
input.refresh()
let before=posted.count
grant6(false,false)
for _ in 0..<100 {precondition(send6("measure"))}
precondition(!send6("move",["x":1,"y":1]) && posted.count==before)
print("No-input transport measurement passed")

// Repeat through an injected sink only. No events reach the operating system.
axAllowed=true
let clickKinds:[(CGEventType,CGEventType)]=[
    (.leftMouseDown,.leftMouseUp),(.rightMouseDown,.rightMouseUp),(.otherMouseDown,.otherMouseUp)
]
for (id,repetitions,count) in [(0,100,1),(0,30,2),(1,20,1),(2,20,1)] {
    grant6(true,false)
    for _ in 0..<repetitions {
        posted=[]
        precondition(send6("click",["button":id,"count":count]))
        precondition(posted.count==count*2)
        for (i,event) in posted.enumerated() {
            precondition(event.type==(i%2==0 ? clickKinds[id].0 : clickKinds[id].1))
            precondition(event.getIntegerValueField(.mouseEventClickState)==Int64(i/2+1))
        }
    }
}
grant6(true,false)
posted=[]
for i in 0..<100 {precondition(send6("move",["x":i-50,"y":50-i]))}
precondition(posted.count==100 && posted.allSatisfy{$0.type == .mouseMoved})
for i in 0..<50 {precondition(send6("scroll",["x":0,"y":i%2==0 ? -10 : 10]))}
precondition(posted.suffix(50).allSatisfy{$0.type == .scrollWheel})
print("Repeated click, double click, movement and scroll event pairs passed")

for i in 0..<30 {
    input.attach(true)
    grant6(true,true)
    posted=[]
    testCursor=CGPoint(x:100,y:100)
    precondition(send6("drag",["down":true]))
    precondition(send6("move",["x":30,"y":-10]))
    precondition(!send6("key",["code":"A","mods":0]))
    testCursor=nil
    switch i%5 {
    case 0: input.attach(false)
    case 1: precondition(send6("drag",["down":false]))
    case 2: input.grant(mouse:false,keys:true)
    case 3: precondition(send6("release"))
    default: axAllowed=false;input.refresh();axAllowed=true
    }
    input.release()
    precondition(!input.dragging && posted.map{$0.type} == [.leftMouseDown,.leftMouseDragged,.leftMouseUp])
    precondition(posted.last?.location==CGPoint(x:130,y:90))
}
testCursor=CGPoint(x:100,y:100)
grant6(true,false)
posted=[]
precondition(send6("drag",["down":true]))
Thread.sleep(forTimeInterval:1.6) // Deliberately block timer delivery.
precondition(!send6("keep") && !input.pointer && !input.dragging)
precondition(posted.map{$0.type} == [.leftMouseDown,.leftMouseUp])
print("Drag recovery without cursor location and delayed watchdog passed")

grant6(false,true)
let flags6:[CGEventFlags]=[.maskCommand,.maskAlternate,.maskControl,.maskShift]
for bits in 0...15 {
    posted=[]
    precondition(send6("key",["code":"A","mods":bits]))
    precondition(posted.map{$0.type} == [.keyDown,.keyUp] && posted[1].flags.isEmpty)
    for (bit,flag) in flags6.enumerated(){
        precondition(posted[0].flags.contains(flag)==(bits & (1<<bit) != 0))
    }
}
posted=[]
for _ in 0..<100 {precondition(send6("key",["code":"Backspace","mods":0]))}
precondition(posted.count==200 && posted.allSatisfy{$0.flags.isEmpty})
grant6(false,true)
for offset in 0..<30 {
    posted=[]
    let testValue=String(repeating:"a",count:offset)+"값 값 ✅ ❤️ 👨‍👩‍👧‍👦 😊 e\u{301} 🇰🇷\n"
    precondition(send6("text",["text":testValue]))
    var received=[UInt16]()
    let boundaries=Set(testValue.indices.map{$0.utf16Offset(in:testValue)}+[testValue.utf16.count])
    for event in posted where event.type == .keyDown {
        var buffer=[UInt16](repeating:0,count:20),length=0
        event.keyboardGetUnicodeString(maxStringLength:20,actualStringLength:&length,unicodeString:&buffer)
        received.append(contentsOf:buffer.prefix(length))
        precondition(boundaries.contains(received.count))
    }
    precondition(received==Array(testValue.utf16))
}
print("All modifier masks, 100 deletions and 30 Unicode chunk boundaries passed")
grant6(true,false)
precondition(input.info["capsLock"] == nil && input.info["language"] == nil)
grant6(false,true)
precondition(input.info["capsLock"] is Bool)
for _ in 0..<30 {
    posted=[]
    precondition(send6("key",["code":"Space","mods":4]))
    precondition(posted.count==2 && posted[0].flags.contains(.maskControl) && posted[1].flags.isEmpty)
}
for _ in 0..<1000 {
    Thread.sleep(forTimeInterval:0.01) // Preserve the production 150 frames/s limit.
    posted=[]
    precondition(send6("text",["text":"값Az09!日本語🙂"]))
    precondition(posted.count==2)
}
print("Keyboard privacy, 30 input-source chords and 1000 multilingual packets passed (event sink)")

// Process-local notifications only. Never suspend or unlock the host.
let sleepingAgent=Agent(ephemeral:true)
sleepingAgent.remote.attach(true)
let initialEpoch=sleepingAgent.remote.info["epoch"] as! String
let workspaceEvents=NSWorkspace.shared.notificationCenter
workspaceEvents.post(name:NSWorkspace.willSleepNotification,object:nil)
let sleepingEpoch=sleepingAgent.remote.info["epoch"] as! String
precondition(!sleepingAgent.remote.connected && sleepingEpoch != initialEpoch)
workspaceEvents.post(name:NSWorkspace.didWakeNotification,object:nil)
precondition(!sleepingAgent.remote.pointer && !sleepingAgent.remote.keyboard)
precondition(sleepingAgent.remote.info["epoch"] as? String != sleepingEpoch)
print("Local sleep/wake notifications invalidate input grants and epochs")
