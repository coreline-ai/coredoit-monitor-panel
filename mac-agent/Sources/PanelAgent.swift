import SwiftUI
import ServiceManagement
import UniformTypeIdentifiers

final class AgentDelegate:NSObject,NSApplicationDelegate {
    let agent=Agent()
    private var window:NSWindow?

    func applicationDidFinishLaunching(_ notification:Notification) {
        let defaults=UserDefaults.standard
        if !agent.paired.isEmpty && defaults.bool(forKey:"resumeSharing") {
            agent.lan=defaults.bool(forKey:"lastLAN")
            agent.start()
        }
        if CommandLine.arguments.contains("--settings") {showSettings()}
    }
    func applicationShouldHandleReopen(_ sender:NSApplication,hasVisibleWindows flag:Bool)->Bool {
        showSettings()
        return true
    }
    func showSettings() {
        if window == nil {
            let w=NSWindow(contentViewController:NSHostingController(rootView:AgentMenu(a:agent)))
            w.title="Coredoit Mac Agent"
            w.styleMask=[.titled,.closable,.miniaturizable]
            w.isReleasedWhenClosed=false
            w.center()
            window=w
        }
        NSApp.activate(ignoringOtherApps:true)
        window?.makeKeyAndOrderFront(nil)
    }
}

@main
struct PanelAgent:App {
    @NSApplicationDelegateAdaptor(AgentDelegate.self) private var delegate
    var agent:Agent { delegate.agent }
    var body:some Scene {
        MenuBarExtra("Coredoit Panel",systemImage:agent.running ? "rectangle.connected.to.line.below" : "rectangle.inset.filled") {
            VStack {
                AgentMenu(a:agent)
                Button("별도 창에서 열기"){delegate.showSettings()}.padding(.bottom,12)
            }
        }.menuBarExtraStyle(.window)
    }
}

struct AgentMenu:View {
    @ObservedObject var a:Agent
    @AppStorage("resumeSharing") private var resumeSharing=false
    @State private var login=SMAppService.mainApp.status == .enabled
    @State private var error=""
    @State private var removing=false
    var body:some View {
        VStack(alignment:.leading,spacing:12) {
            HStack {
                Image(systemName:"macbook.and.ipad").font(.title).foregroundStyle(.yellow)
                VStack(alignment:.leading) {
                    Text("Coredoit  /  Mac").font(.headline)
                    Text(a.status).foregroundStyle(.secondary)
                }
                Spacer()
                Button(a.running ? "중지" : "공유 시작"){if a.running {a.stop()} else {a.start()}}
                    .buttonStyle(.borderedProminent)
            }
            Picker("연결",selection:$a.lan) {
                Text("USB 전용").tag(false)
                Text("로컬 네트워크").tag(true)
            }.pickerStyle(.segmented).disabled(a.running)
            if a.running {
                Text("\(a.address)   ·   \(String(Wire.port))").monospacedDigit().textSelection(.enabled)
                if a.paired.isEmpty {
                    if !a.pending.isEmpty {
                        Text("태블릿과 같은 코드일 때만 승인하세요.")
                        Text(a.pending).font(.title.monospaced()).foregroundStyle(.orange)
                        HStack {
                            Button("읽기 전용 승인"){a.approve()}
                            Button("거절"){a.reject()}
                        }
                    } else if !a.invitation.isEmpty {
                        if let image=a.qr {
                            Image(nsImage:image).interpolation(.none).padding(12).background(.white)
                        }
                        Text("2분 안에 QR을 읽거나 태블릿에서 직접 연결하세요.").font(.caption)
                        Button("초대 취소"){a.reject()}
                    } else {
                        Button("태블릿 초대 · 2분"){a.invite()}.disabled(a.address.isEmpty && !a.lan)
                    }
                }
            }
            if !a.paired.isEmpty {
                Divider()
                HStack {
                    Text("등록 기기  "+Wire.hash(Data(a.paired.utf8)).prefix(8)).monospaced()
                    Spacer()
                    Button("등록 해제",role:.destructive){removing=true}
                        .confirmationDialog("태블릿 등록을 해제하고 공유를 중지할까요?",isPresented:$removing){
                            Button("등록 해제",role:.destructive){a.revoke()}
                            Button("취소",role:.cancel){}
                        }
                }
                Toggle("앱 실행 시 마지막 공유 방식으로 재개 · 읽기 전용",isOn:$resumeSharing)
                if a.running {
                    Text("이번 공유에서 허용").font(.headline)
                    ScrollView {
                        VStack(alignment:.leading,spacing:8) {
                            ForEach(Controls.groups,id:\.0) { id,name in
                                Toggle(name,isOn:Binding(get:{a.grants.contains(id)},set:{ flag in
                                    if flag {a.grants.insert(id)} else {a.grants.remove(id)}
                                }))
                            }
                            ForEach(a.controls.apps,id:\.self){ id in
                                HStack {
                                    Text(Controls.name(id))
                                    Spacer()
                                    Button("제거"){a.controls.save(a.controls.apps.filter{$0 != id})}
                                }
                            }
                            Button("실행할 앱 등록…"){
                                let picker=NSOpenPanel()
                                picker.allowedContentTypes=[.application]
                                if picker.runModal() == .OK,let url=picker.url,let id=Bundle(url:url)?.bundleIdentifier,
                                   !a.controls.apps.contains(id),a.controls.apps.count<24 {
                                    a.controls.save(a.controls.apps+[id])
                                }
                            }
                        }.frame(maxWidth:.infinity,alignment:.leading)
                    }.frame(height:240)
                    Text("Music·Keynote는 자동화, 작업 공간과 잠금은 손쉬운 사용 승인이 필요합니다.").font(.caption).foregroundStyle(.secondary)
                }
            }
            Divider()
            HStack {
                Toggle("로그인 시 실행",isOn:$login).onChange(of:login){ value in
                    do {
                        if value {try SMAppService.mainApp.register()} else {try SMAppService.mainApp.unregister()}
                        error=""
                    } catch {self.error="시스템 설정에서 로그인 항목을 확인하세요."}
                }
                Spacer()
                Button("종료"){a.stop();NSApp.terminate(nil)}
            }
            if !error.isEmpty {Text(error).foregroundStyle(.orange)}
        }.padding(18).frame(width:356)
    }
}
