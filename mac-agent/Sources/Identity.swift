import Foundation
import Security

struct AgentIdentity {
    let identity: SecIdentity
    let pin: String
    enum Failure: Error { case credential, generation, invalid }

    // Production uses a persistent, device-only Keychain entry. Tests never read it.
    init(temporary: Bool = false) throws {
        let query: Packet = [
            kSecClass as String:kSecClassGenericPassword,
            kSecAttrService as String:"com.coredoit.panel.agent.tls.v1",
            kSecAttrAccount as String:"localhost"
        ]
        var item:CFTypeRef?
        let lookup = query.merging([kSecReturnData as String:true]) { _,b in b }
        let status = temporary ? errSecItemNotFound : SecItemCopyMatching(lookup as CFDictionary,&item)
        let data:Data
        if status == errSecItemNotFound {
            data = try Self.generate()
            if !temporary {
                var save = query
                save[kSecValueData as String] = data
                save[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
                guard SecItemAdd(save as CFDictionary,nil) == errSecSuccess else { throw Failure.credential }
            }
        } else {
            guard status == errSecSuccess, let saved = item as? Data else {throw Failure.credential}
            data = saved
        }
        let pair = try PropertyListDecoder().decode([Data].self,from:data)
        let options = [kSecAttrKeyType:kSecAttrKeyTypeRSA,kSecAttrKeyClass:kSecAttrKeyClassPrivate] as CFDictionary
        guard pair.count==2, let cert = SecCertificateCreateWithData(nil,pair[0] as CFData),
              let key = SecKeyCreateWithData(pair[1] as CFData,options,nil),
              let id = SecIdentityCreate(nil,cert,key) else {throw Failure.invalid}
        identity = id
        pin = Wire.hash(pair[0])
    }

    private static func generate() throws -> Data {
        let fm = FileManager.default
        let dir = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try fm.createDirectory(at:dir,withIntermediateDirectories:false,attributes:[.posixPermissions:0o700])
        defer {try? fm.removeItem(at:dir)}
        func run(_ args:[String]) throws {
            let p = Process()
            p.currentDirectoryURL = dir
            p.executableURL = URL(fileURLWithPath:"/usr/bin/openssl")
            p.arguments = args
            p.standardError = FileHandle.nullDevice
            try p.run()
            p.waitUntilExit()
            guard p.terminationStatus==0 else {throw Failure.generation}
        }
        try run(["req","-new","-x509","-newkey","rsa:2048","-nodes","-sha256","-days","3650",
                 "-subj","/CN=Coredoit Panel","-keyout","key.pem","-outform","DER","-out","cert.der"])
        try run(["rsa","-in","key.pem","-outform","DER","-out","key.der"])
        return try PropertyListEncoder().encode(["cert.der","key.der"].map {try Data(contentsOf:dir.appendingPathComponent($0))})
    }
}
