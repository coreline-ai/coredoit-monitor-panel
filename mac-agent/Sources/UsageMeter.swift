import Foundation

// Access state only on the main queue. A late result cannot revive a revoked grant.
final class UsageMeter {
    private var snapshot:Packet = [:]
    private var generation=UUID()
    private var next=0.0
    private var busy=false

    func clear() {
        generation=UUID()
        next=0
        snapshot=[:]
    }
    func read()->Packet {
        let now=ProcessInfo.processInfo.systemUptime
        if !busy && now>=next {
            let id=generation
            busy=true
            next=now+120
            DispatchQueue.global(qos:.utility).async {
                let result=Self.collect()
                DispatchQueue.main.async {
                    self.busy=false
                    if self.generation==id { self.snapshot=result }
                }
            }
        }
        return snapshot
    }
    static func collect(_ mode:String="")->Packet {
        let failure:Packet=["error":true]
        guard let url=Bundle.main.url(forResource:"usage",withExtension:"py") else {return failure}
        let p=Process(), pipe=Pipe()
        p.executableURL=URL(fileURLWithPath:"/usr/bin/python3")
        p.arguments=["-I",url.path]+(mode.isEmpty ? [] : [mode])
        p.standardInput=FileHandle.nullDevice
        p.standardOutput=pipe
        p.standardError=FileHandle.nullDevice
        do {
            try p.run()
            let data=pipe.fileHandleForReading.readDataToEndOfFile()
            p.waitUntilExit()
            guard p.terminationStatus==0 else {return failure}
            if !mode.isEmpty {return ["ok":true]}
            guard data.count<=4096,
                  let results=try JSONSerialization.jsonObject(with:data) as? Packet else {return failure}
            return results
        } catch {return failure}
    }
}
