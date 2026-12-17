import SwiftUI

/// ADB routing is independent of the pinned WSS identity. Never grant input here.
final class USBBridge:ObservableObject {
    @Published private(set) var selected=UserDefaults.standard.string(forKey:"usbTablet") ?? ""
    @Published private(set) var devices=[String:String]()
    @Published private(set) var status=""
    private var busy=false
    private var next=0.0
    private var generation=0

    func select(_ serial:String) {
        devices=[:]
        selected=serial
        UserDefaults.standard.set(serial,forKey:"usbTablet")
        reset()
        poll()
    }
    func reset(){
        generation+=1
        status=""
        next=0
    }
    func poll(scan:Bool=false){
        let now=ProcessInfo.processInfo.systemUptime
        guard !busy,scan || (!selected.isEmpty && now>=next) else {return}
        guard let script=Bundle.main.url(forResource:"usb",withExtension:"sh") else {
            status="USB 도구가 없습니다"; return
        }
        let token=generation
        let args=scan ? ["--scan"] : ["--ensure",selected]
        busy=true
        next=now+3
        if scan {status="USB 기기 검색 중…"}
        DispatchQueue.global(qos:.utility).async {
            let process=Process(),pipe=Pipe()
            process.executableURL=URL(fileURLWithPath:"/bin/bash")
            process.arguments=[script.path]+args
            process.standardOutput=pipe
            process.standardError=FileHandle.nullDevice
            var output=""
            do {
                try process.run()
                DispatchQueue.global().asyncAfter(deadline:.now()+7){
                    if process.isRunning {process.terminate()}
                }
                process.waitUntilExit()
                output=String(decoding:pipe.fileHandleForReading.readDataToEndOfFile(),as:UTF8.self)
                    .trimmingCharacters(in:.whitespacesAndNewlines)
            }catch{}
            let result=output
            DispatchQueue.main.async { [weak self] in
                guard let self else {return}
                self.busy=false
                guard token==self.generation else {return}
                if scan {
                    var found=[String:String]()
                    for line in result.split(separator:"\n"){
                        let parts=line.split(separator:" ")
                        guard parts.count==4,["5037","5041"].contains(parts[1]) else {continue}
                        let id=String(parts[0])
                        found[id]="\(parts[3]) · …\(id.suffix(4))"
                    }
                    self.devices=found
                    self.status=found.isEmpty ? (result=="adb 설치 필요" ? result : "USB 케이블과 디버깅 승인을 확인하세요") : "연결할 태블릿을 선택하세요"
                }else{
                    self.status=result.isEmpty ? "USB 확인 재시도 중" : result
                }
            }
        }
    }
}

struct USBBridgeControls:View {
    @ObservedObject var bridge:USBBridge
    var body:some View {
        VStack(alignment:.leading,spacing:6){
            HStack {
                Label("USB 자동 복구",systemImage:"cable.connector")
                Spacer()
                Button("기기 찾기"){bridge.poll(scan:true)}
            }
            if !bridge.devices.isEmpty {
                ForEach(bridge.devices.keys.sorted(),id:\.self){id in
                    Button(bridge.devices[id] ?? "Android"){bridge.select(id)}
                        .disabled(id==bridge.selected)
                }
            }
            if !bridge.selected.isEmpty {
                HStack {
                    Text("선택한 기기 · …"+bridge.selected.suffix(4))
                    Spacer()
                    Button("자동 복구 끄기"){bridge.select("")}
                }
            }
            Text(bridge.status.isEmpty ? "처음 한 번만 USB 기기를 선택하세요." : bridge.status)
                .font(.callout).foregroundStyle(.secondary)
        }
    }
}
