import AudioToolbox
import AppKit
import CoreAudio
import IOKit.graphics

private enum Sound {
    static let system=AudioObjectID(kAudioObjectSystemObject)
    static func address(_ selector:UInt32,_ scope:UInt32=kAudioObjectPropertyScopeGlobal)->AudioObjectPropertyAddress {
        .init(mSelector:selector,mScope:scope,mElement:kAudioObjectPropertyElementMain)
    }
    static func read<T>(_ object:UInt32,_ selector:UInt32,_ defaultValue:T,_ scope:UInt32=kAudioObjectPropertyScopeGlobal)->T? {
        var addr=address(selector,scope), value=defaultValue
        var size=UInt32(MemoryLayout<T>.size)
        let rc=withUnsafeMutableBytes(of:&value) {
            AudioObjectGetPropertyData(object,&addr,0,nil,&size,$0.baseAddress!)
        }
        return rc == noErr ? value : nil
    }
    static func write<T>(_ device:UInt32,_ selector:UInt32,_ value:T,_ scope:UInt32=kAudioDevicePropertyScopeOutput)->Bool {
        var addr=address(selector,scope)
        return withUnsafeBytes(of:value) {
            AudioObjectSetPropertyData(device,&addr,0,nil,UInt32($0.count),$0.baseAddress!)==noErr
        }
    }
    static var device:UInt32 {read(system,kAudioHardwarePropertyDefaultOutputDevice,UInt32(0)) ?? 0}
    static let volume=kAudioHardwareServiceDeviceProperty_VirtualMainVolume
    static let mute=kAudioDevicePropertyMute
    static let out=kAudioDevicePropertyScopeOutput
    static func writable(_ selector:UInt32)->Bool {
        var a=address(selector,out)
        var yes:DarwinBoolean=false
        return AudioObjectIsPropertySettable(device,&a,&yes)==noErr && yes.boolValue
    }
    static func outputs()->[UInt32:String] {
        var a=address(kAudioHardwarePropertyDevices)
        var size:UInt32=0
        guard AudioObjectGetPropertyDataSize(system,&a,0,nil,&size)==noErr,size>0 else {return [:]}
        var ids=[UInt32](repeating:0,count:Int(size/4))
        guard AudioObjectGetPropertyData(system,&a,0,nil,&size,&ids)==noErr else {return [:]}
        var result=[UInt32:String]()
        for id in ids {
            var streams=address(kAudioDevicePropertyStreams,out)
            guard AudioObjectGetPropertyDataSize(id,&streams,0,nil,&size)==noErr,size>0 else {continue}
            if let name=read(id,kAudioObjectPropertyName,Optional<Unmanaged<CFString>>.none) ?? nil {
                result[id]=name.takeRetainedValue() as String
            }
        }
        return result
    }
}

private func brightness(_ value:Int?=nil)->Int? {
    var it:io_iterator_t=0
    guard IOServiceGetMatchingServices(kIOMainPortDefault,IOServiceMatching("IODisplayConnect"),&it)==KERN_SUCCESS else {return nil}
    defer {IOObjectRelease(it)}
    while true {
        let display=IOIteratorNext(it)
        if display==0 {return nil}
        defer {IOObjectRelease(display)}
        var current:Float=0
        guard IODisplayGetFloatParameter(display,0,kIODisplayBrightnessKey as CFString,&current)==KERN_SUCCESS else {continue}
        if let value, IODisplaySetFloatParameter(display,0,kIODisplayBrightnessKey as CFString,Float(value)/100) != KERN_SUCCESS {return nil}
        return Int(current*100)
    }
}

struct Controls {
    static let groups=[
        ("ai","AI 사용량 · Claude / Codex / Grok"),
        ("volume","음량과 음소거"),("output","출력 장치 전환"),("light","지원 화면 밝기"),
        ("music","음악 앱 제어"),("track","음악 앱 곡명과 표지"),("appsInfo","CPU·메모리 상위 앱 이름"),
        ("launch","등록한 앱 열기"),("slides","Keynote 슬라이드"),("spaces","데스크톱과 Mission Control"),
        ("lock","화면 잠금"),("sleep","디스플레이 잠자기")
    ]
    static let padGrants=Set(["volume","output","light","music","launch","slides","spaces","lock","sleep"])
    static func hints(_ grants:Set<String>,actions:[[String:String]])->[String] {
        let ids=Set(actions.compactMap{$0["id"]})
        var notes=[String]()
        if !padGrants.isSubset(of:grants) {notes.append("Mac Agent에서 필요한 제어 항목을 허용하세요.")}
        if grants.contains("volume") && !ids.contains("volume") {notes.append("현재 출력 장치에서 시스템 음량 조절을 지원하지 않습니다.")}
        if grants.contains("output") && !ids.contains(where:{$0.hasPrefix("output:")}) {notes.append("전환할 오디오 출력 장치가 없습니다.")}
        if grants.contains("light") && !ids.contains("light") {notes.append("연결된 화면에서 밝기 제어를 지원하지 않습니다.")}
        if grants.contains("launch") && !ids.contains(where:{$0.hasPrefix("app:")}) {notes.append("Mac Agent에서 실행할 앱을 등록하세요.")}
        if grants.contains("slides") && !ids.contains("forward") {notes.append("Keynote를 맨 앞에 두고 발표를 시작하세요.")}
        if (grants.contains("spaces") && !ids.contains("mission")) || (grants.contains("lock") && !ids.contains("lock")) {
            notes.append("공간 이동과 잠금은 Mac 손쉬운 사용에서 Agent 승인이 필요합니다.")
        }
        return notes
    }
    var apps=UserDefaults.standard.stringArray(forKey:"approvedApps") ?? []
    private var track=Packet()
    private var lastArtwork=""
    private var lastApps=[String]()
    mutating func resendButtons(){lastApps=[]}
    mutating func clear(){track=[:];lastArtwork="";lastApps=[]}
    mutating func save(_ list:[String]) {
        apps=list
        UserDefaults.standard.set(list,forKey:"approvedApps")
    }
    static func url(_ id:String)->URL? {NSWorkspace.shared.urlForApplication(withBundleIdentifier:id)}
    static func name(_ id:String)->String {url(id)?.deletingPathExtension().lastPathComponent ?? id}
    var musicOpen:Bool {!NSRunningApplication.runningApplications(withBundleIdentifier:"com.apple.Music").isEmpty}
    var keynote:Bool {NSWorkspace.shared.frontmostApplication?.bundleIdentifier=="com.apple.iWork.Keynote"}

    func actions(_ grants:Set<String>)->[[String:String]] {
        var items=[[String:String]]()
        func add(_ id:String,_ label:String,_ group:String){
            items.append(["id":id,"label":label,"group":group])
        }
        if grants.contains("volume") {
            if Sound.writable(Sound.volume) {add("volume","음량","오디오")}
            if Sound.writable(Sound.mute) {add("mute","음소거 전환","오디오")}
        }
        if grants.contains("output") {
            for (id,name) in Sound.outputs().sorted(by:{$0.key<$1.key}) where id != Sound.device {
                add("output:\(id)",name,"출력 장치")
            }
        }
        if grants.contains("light"),brightness() != nil {add("light","화면 밝기","화면")}
        if grants.contains("music"), !musicOpen, Self.url("com.apple.Music") != nil {
            add("openMusic","음악 앱 열기","Music")
        }
        if grants.contains("music"),musicOpen {
            add("prev","이전 곡","Music");add("play","재생 · 일시정지","Music");add("next","다음 곡","Music")
        }
        if grants.contains("launch") {
            for id in apps where Self.url(id) != nil {add("app:"+id,Self.name(id),"앱")}
        }
        if grants.contains("slides"),keynote {
            add("back","이전 슬라이드","Keynote");add("forward","다음 슬라이드","Keynote")
        }
        if grants.contains("spaces"),AXIsProcessTrusted(){
            add("left","이전 공간","작업 공간");add("mission","Mission Control","작업 공간");add("right","다음 공간","작업 공간")
        }
        if grants.contains("lock"),AXIsProcessTrusted(){add("lock","Mac 화면 잠금","화면")}
        if grants.contains("sleep") {add("sleep","화면 잠자기","화면")}
        return items
    }

    // Only local constants are passed to AppleScript. No network strings are evaluated.
    private func script(_ source:String)->NSAppleEventDescriptor? {
        var error:NSDictionary?
        let result=NSAppleScript(source:"with timeout of 3 seconds\n"+source+"\nend timeout")?.executeAndReturnError(&error)
        return error==nil ? result : nil
    }
    func run(_ id:String,value:Int?)->Bool {
        if id=="openMusic", let url=Self.url("com.apple.Music") {return NSWorkspace.shared.open(url)}
        if id.hasPrefix("app:") {
            let app=String(id.dropFirst(4))
            guard apps.contains(app),let url=Self.url(app) else {return false}
            return NSWorkspace.shared.open(url)
        }
        if id.hasPrefix("output:"),let target=UInt32(id.dropFirst(7)),Sound.outputs()[target] != nil {
            return Sound.write(Sound.system,kAudioHardwarePropertyDefaultOutputDevice,target,kAudioObjectPropertyScopeGlobal)
        }
        if let op=["prev":"previous track","play":"playpause","next":"next track"][id],musicOpen {
            return script("tell application id \"com.apple.Music\" to "+op) != nil
        }
        if let op=["back":"show previous","forward":"show next"][id],keynote {
            guard script("tell application id \"com.apple.iWork.Keynote\" to return playing")?.booleanValue==true else {return false}
            return script("tell application id \"com.apple.iWork.Keynote\" to "+op) != nil
        }
        if let key=[ "left":123,"right":124,"mission":126,"lock":12 ][id],AXIsProcessTrusted(){
            for down in [true,false] {
                guard let e=CGEvent(keyboardEventSource:nil,virtualKey:CGKeyCode(key),keyDown:down) else {return false}
                e.flags = id=="lock" ? [.maskControl,.maskCommand] : .maskControl
                e.post(tap:.cghidEventTap)
            }
            return true
        }
        switch id {
        case "volume":
            guard let v=value,(0...100).contains(v) else {return false}
            return Sound.write(Sound.device,Sound.volume,Float(v)/100)
        case "light":
            guard let v=value,(5...100).contains(v) else {return false}
            return brightness(v) != nil
        case "mute":
            guard let current=Sound.read(Sound.device,Sound.mute,UInt32(0),Sound.out) else {return false}
            return Sound.write(Sound.device,Sound.mute,UInt32(1)-current)
        case "sleep":
            let p=Process()
            p.executableURL=URL(fileURLWithPath:"/usr/bin/pmset")
            p.arguments=["displaysleepnow"]
            do {try p.run();return true} catch {return false}
        default:return false
        }
    }
    mutating func append(to m:inout Packet,grants:Set<String>,seq:Int) {
        if grants.contains("volume") {
            m["volume"]=Sound.read(Sound.device,Sound.volume,Float(0),Sound.out).map{Int($0*100)}
            m["muted"]=Sound.read(Sound.device,Sound.mute,UInt32(0),Sound.out).map{$0 != 0}
        }
        if grants.contains("output") {m["output"]=Sound.outputs()[Sound.device]}
        if grants.contains("light") {m["light"]=brightness()}
        let current=grants.contains("launch") ? Array(apps.prefix(8)) : []
        if current != lastApps {
            var buttons=[String:String]()
            for id in current {
                if let url=Self.url(id) {buttons["app:"+id]=Hardware.icon(NSWorkspace.shared.icon(forFile:url.path))}
            }
            m["buttons"]=buttons
            lastApps=current
        }
        guard grants.contains("track"),musicOpen else {track=[:];lastArtwork="";return}
        if seq%3==1 {
            track=[:]
            if let title=script("tell application id \"com.apple.Music\" to if player state is playing then return name of current track")?.stringValue {
                track["title"]=String(title.prefix(140))
                let artist=script("tell application id \"com.apple.Music\" to return artist of current track")?.stringValue ?? ""
                track["artist"]=String(artist.prefix(140))
                let duration=script("tell application id \"com.apple.Music\" to return duration of current track")?.doubleValue ?? 0
                let position=script("tell application id \"com.apple.Music\" to return player position")?.doubleValue ?? 0
                if duration>0,duration<86400,position>=0,position<=duration {
                    track["duration"]=Int(duration)
                    track["position"]=Int(position)
                }
                let signature=artist+"|"+title
                if signature != lastArtwork {
                    lastArtwork=signature
                    if let art=script("tell application id \"com.apple.Music\" to return raw data of artwork 1 of current track")?.data,
                       art.count<8_000_000,let source=CGImageSourceCreateWithData(art as CFData,nil),
                       let thumb=CGImageSourceCreateThumbnailAtIndex(source,0,[kCGImageSourceCreateThumbnailFromImageAlways:true,kCGImageSourceThumbnailMaxPixelSize:320] as CFDictionary),
                       let jpeg=NSBitmapImageRep(cgImage:thumb).representation(using:.jpeg,properties:[.compressionFactor:0.77]),jpeg.count<64000 {
                        m["art"]=jpeg.base64EncodedString()
                    }
                }
            } else {lastArtwork=""}
        }
        for (key,value) in track {m[key]=value}
    }
}
