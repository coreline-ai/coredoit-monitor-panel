import Foundation
import CryptoKit

typealias Packet = [String:Any]

enum Wire {
    static let port: UInt16 = 47181
    static func decode(_ data: Data) -> Packet? {
        guard data.count <= 4096,
              let p = try? JSONSerialization.jsonObject(with: data) as? Packet,
              p["v"] as? Int == 1, p["type"] is String else { return nil }
        return p
    }
    static func validInvite(_ ticket:String?,expected:String,deadline:Date,now:Date=Date())->Bool {
        guard !expected.isEmpty,now<deadline else {return false}
        return ticket==nil || ticket=="" || ticket==expected
    }
    static func probe(_ packet:Packet,session:String)->(Int,Int)? {
        guard !session.isEmpty,packet["session"] as? String==session,packet["type"] as? String=="probe",
              let token=packet["token"] as? Int,token>=0,let seconds=packet["interval"] as? Int,
              [1,3,5].contains(seconds) else {return nil}
        return (token,seconds)
    }
    static func hash(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }
    static func proof(_ pin:String, _ nonce:String, _ key:String) -> Data {
        Data("Panel-v1|\(pin)|\(nonce)|\(key)".utf8)
    }
    static func matches(_ proof:Data, signature:String, key:String) -> Bool {
        guard let raw = Data(base64Encoded:key), let sig = Data(base64Encoded:signature),
              let publicKey = try? P256.Signing.PublicKey(x963Representation:raw),
              let parsed = try? P256.Signing.ECDSASignature(derRepresentation:sig) else {return false}
        return publicKey.isValidSignature(parsed, for:proof)
    }
}

struct RequestGate {
    private var last = 0
    mutating func accept(_ packet:Packet, session:String, allowed:Set<String>) -> Bool {
        guard packet["session"] as? String == session, let id = packet["id"] as? Int,
              id > last, let action = packet["action"] as? String else {return false}
        last = id
        return allowed.contains(action)
    }
}

// One ordered input stream per explicit grant. Never reuse a grant after teardown.
struct InputGate {
    private(set) var epoch=UUID().uuidString
    private(set) var index=0
    private var since=0.0
    private var count=0
    mutating func accept(_ message:Packet,now:Double)->Bool {
        guard message["epoch"] as? String==epoch,
              let n=message["n"] as? Int,n==index+1 else {return false}
        if now-since>=1 {count=0;since=now}
        guard count<150 else {return false}
        count+=1
        index=n
        return true
    }
}
