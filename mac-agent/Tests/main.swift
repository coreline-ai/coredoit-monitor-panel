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
