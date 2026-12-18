import SwiftUI
import ServiceManagement
import UniformTypeIdentifiers

private let recoveryJob="com.coredoit.panel.agent.recovery"
private var supervised:Bool { CommandLine.arguments.contains("--supervised") }
private var installedRecovery:Bool {
    FileManager.default.fileExists(atPath:NSHomeDirectory()+"/Library/LaunchAgents/"+recoveryJob+".plist")
}

final class AgentDelegate:NSObject,NSApplicationDelegate {
    let agent=Agent()
    private var window:NSWindow?

    func applicationWillTerminate(_ notification:Notification) {agent.remote.stop()}
    func applicationDidFinishLaunching(_ notification:Notification) {
        let defaults=UserDefaults.standard
        if supervised && SMAppService.mainApp.status == .enabled {
            try? SMAppService.mainApp.unregister()
        }
        if !agent.paired.isEmpty && defaults.bool(forKey:"resumeSharing") && !defaults.bool(forKey:"sharingPaused") {
            agent.lan=defaults.bool(forKey:"lastLAN")
            agent.start()
        }
        // A manual launch should surface the controls when sharing is off.
        if CommandLine.arguments.contains("--settings") ||
            (!agent.running && (!supervised || agent.paired.isEmpty) && SMAppService.mainApp.status != .enabled) {showSettings()}
    }
    func applicationShouldHandleReopen(_ sender:NSApplication,hasVisibleWindows flag:Bool)->Bool {
        showSettings()
        return true
    }
    func showSettings() {
        if window == nil {
            let w=NSWindow(contentViewController:NSHostingController(rootView:AgentMenu(a:agent,standalone:true)))
            w.title="Coredoit Mac Agent"
            w.styleMask=[.titled,.closable,.miniaturizable,.resizable]
            w.setContentSize(NSSize(width:490,height:min(680,(NSScreen.main?.visibleFrame.height ?? 760)-60)))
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
        MenuBarExtra {
            VStack {
                AgentMenu(a:agent)
                Button("별도 창에서 열기"){delegate.showSettings()}.padding(.bottom,12)
            }
        } label: {
            ConnectionLabel(agent:agent,input:agent.remote)
        }.menuBarExtraStyle(.window)
    }
}

private struct ConnectionLabel:View {
    @ObservedObject var agent:Agent
    @ObservedObject var input:RemoteInput
    var body:some View {
        let active=input.pointer || input.keyboard
        let symbol=active ? "keyboard.fill" : input.connected ? "rectangle.connected.to.line.below" : agent.running ? "display" : "display.slash"
        Image(systemName:symbol).accessibilityLabel(active ? "Coredoit 입력 허용 중" : input.connected ? "Coredoit 연결됨" : "Coredoit 연결 안 됨")
    }
}

private struct DashboardCard<Content: View>: View {
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10, content: content)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(Color(nsColor: .controlBackgroundColor), in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(.secondary.opacity(0.14)))
    }
}

struct AgentMenu: View {
    @ObservedObject var a: Agent
    var standalone = false
    @AppStorage("resumeSharing") private var resumeSharing = false
    @State private var login = SMAppService.mainApp.status == .enabled
    @State private var error = ""
    @State private var removing = false
    @State private var diagnostic = false
    @State private var showApps = false

    var body: some View {
        VStack(spacing: 0) {
            header.padding(16)
            if a.running && !a.paired.isEmpty {
                RemotePermissions(input: a.remote)
                    .padding(.horizontal, 14).padding(.bottom, 12)
            }
            Divider()
            ScrollView {
                VStack(spacing: 12) {
                    connection
                    if !a.paired.isEmpty && a.running {
                        controls
                        registeredApps
                    }
                    preferences
                }
                .padding(14)
            }
            Divider()
            HStack {
                Button { diagnostic = true } label: {
                    Label("AI 진단 · Claude 수집기 관리", systemImage: "waveform.path.ecg")
                }
                .buttonStyle(.borderless)
                .sheet(isPresented: $diagnostic) { UsageDiagnostics() }
                Spacer()
                Button("종료") { a.stop(); NSApp.terminate(nil) }
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
        }
        .background(Color(nsColor: .windowBackgroundColor))
        .frame(minWidth: 394, idealWidth: standalone ? 490 : 420, maxWidth: standalone ? .infinity : 420,
               minHeight: 400, idealHeight: standalone ? 680 : 530, maxHeight: standalone ? .infinity : 530)
    }

    private var header: some View {
        HStack(spacing: 12) {
            Image(systemName: "macbook.and.ipad")
                .font(.system(size: 22, weight: .medium))
                .foregroundStyle(.black).frame(width: 46, height: 46)
                .background(Color(red: 1, green: 0.83, blue: 0), in: RoundedRectangle(cornerRadius: 13))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text("Coredoit Mac").font(.title3.bold())
                HStack(spacing: 6) {
                    Circle().fill(a.running ? Color.green : Color.secondary)
                        .frame(width: 7, height: 7).accessibilityHidden(true)
                    Text(a.status).font(.callout).foregroundStyle(.secondary)
                }
            }
            Spacer()
            if a.running {
                Button("공유 중지") { UserDefaults.standard.set(true,forKey:"sharingPaused"); a.stop() }
            } else {
                Button("공유 시작") { UserDefaults.standard.removeObject(forKey:"sharingPaused"); a.start() }.buttonStyle(.borderedProminent)
            }
        }
    }

    private var connection: some View {
        DashboardCard {
            HStack {
                Label("태블릿 연결", systemImage: a.lan ? "wifi" : "cable.connector")
                    .font(.headline)
                Spacer()
                if a.running {
                    Text(a.lan ? "로컬 네트워크" : "USB 전용").foregroundStyle(.secondary)
                        .help("공유를 중지하면 연결 방식을 변경할 수 있습니다.")
                }
            }
            if a.running {
                if !a.address.isEmpty {
                    Text(a.address + " · " + String(Wire.port))
                        .font(.system(.body, design: .monospaced)).textSelection(.enabled)
                }
                USBBridgeControls(bridge:a.usb)
                if a.paired.isEmpty { pairing }
            } else {
                Picker("연결 방식", selection: $a.lan) {
                    Text("USB 전용").tag(false)
                    Text("로컬 네트워크").tag(true)
                }.pickerStyle(.segmented).labelsHidden()
                Text(a.lan ? "같은 네트워크에서 이 Mac을 찾을 수 있습니다." : "USB로 연결한 태블릿에만 공유합니다.")
                    .font(.callout).foregroundStyle(.secondary)
            }
            if !a.paired.isEmpty {
                Divider()
                HStack {
                    Text("등록 기기").foregroundStyle(.secondary)
                    Text(String(Wire.hash(Data(a.paired.utf8)).prefix(8))).monospaced()
                    Spacer()
                    Button("등록 해제", role: .destructive) { removing = true }
                        .confirmationDialog("태블릿 등록을 해제하고 공유를 중지할까요?", isPresented: $removing) {
                            Button("등록 해제", role: .destructive) { a.revoke() }
                            Button("취소", role: .cancel) {}
                        }
                }
            }
        }
    }

    @ViewBuilder private var pairing: some View {
        if !a.pending.isEmpty {
            Text("태블릿과 같은 코드일 때만 승인하세요.")
            Text(a.pending).font(.title.monospaced()).textSelection(.enabled)
            HStack {
                Button("읽기 전용 승인") { a.approve() }.buttonStyle(.borderedProminent)
                Button("거절") { a.reject() }
            }
        } else if !a.invitation.isEmpty {
            if let image = a.qr {
                Image(nsImage: image).interpolation(.none).padding(12).background(.white)
                    .accessibilityLabel("태블릿 등록용 QR 코드").frame(maxWidth: .infinity)
            }
            Text("2분 안에 QR을 읽거나 태블릿에서 직접 연결하세요.").font(.callout)
            Button("초대 취소") { a.reject() }
        } else {
            Button("태블릿 초대 · 2분") { a.invite() }.disabled(a.address.isEmpty && !a.lan)
        }
    }

    private var controls: some View {
        DashboardCard {
            HStack {
                Label("이번 공유에서 허용", systemImage: "switch.2").font(.headline)
                Spacer()
                Text("\(a.grants.count) / \(Controls.groups.count)").monospacedDigit().foregroundStyle(.secondary)
            }
            permissionList(pad: false)
            Divider()
            HStack {
                Text("컨트롤 패드").font(.headline)
                Spacer()
                let all = Controls.padGrants.isSubset(of: a.grants)
                Button(all ? "제어 모두 끄기" : "제어 모두 허용") {
                    if all { a.grants.subtract(Controls.padGrants) }
                    else { a.grants.formUnion(Controls.padGrants) }
                }.help("컨트롤 패드 항목에만 적용합니다. 원격 입력과 정보 공유는 별도로 허용합니다.")
            }
            permissionList(pad: true)
            Text("Music과 Keynote는 자동화, 작업 공간과 잠금은 손쉬운 사용 승인이 필요합니다.")
                .font(.callout).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }

    private func permissionList(pad: Bool) -> some View {
        ForEach(Controls.groups.filter { Controls.padGrants.contains($0.0) == pad }, id: \.0) { id, name in
            HStack {
                Text(name).fixedSize(horizontal: false, vertical: true)
                Spacer()
                Toggle(name, isOn: Binding(get: { a.grants.contains(id) }, set: { allow in
                    if allow { a.grants.insert(id) } else { a.grants.remove(id) }
                })).toggleStyle(.switch).controlSize(.small).labelsHidden()
            }
        }
    }

    private var registeredApps: some View {
        DashboardCard {
            DisclosureGroup("실행할 앱  ·  \(a.controls.apps.count) / 24", isExpanded: $showApps) {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(a.controls.apps, id: \.self) { id in
                        HStack {
                            Text(Controls.name(id))
                            Spacer()
                            Button("제거") { a.controls.save(a.controls.apps.filter { $0 != id }) }
                                .accessibilityLabel(Controls.name(id) + " 제거")
                        }
                    }
                    HStack {
                        if a.controls.apps.isEmpty {
                            Button("계산기 등록") { a.controls.save(["com.apple.calculator"]) }
                        }
                        Button("실행할 앱 등록…") { addApp() }.disabled(a.controls.apps.count >= 24)
                    }
                }.padding(.top, 8)
            }
        }
    }

    private func addApp() {
        let picker = NSOpenPanel()
        picker.allowedContentTypes = [.application]
        if picker.runModal() == .OK, let url = picker.url, let id = Bundle(url: url)?.bundleIdentifier,
           !a.controls.apps.contains(id), a.controls.apps.count < 24 {
            a.controls.save(a.controls.apps + [id])
        }
    }

    private var preferences: some View {
        DashboardCard {
            Label("시작 옵션", systemImage: "power").font(.headline)
            if !a.paired.isEmpty {
                Toggle("마지막 공유 방식으로 재개 · 읽기 전용", isOn: $resumeSharing)
            }
            if installedRecovery {
                Label(supervised ? "로그인 시 실행 · 비정상 종료 복구 켜짐" : "자동 복구 등록됨 · 다음 로그인부터 적용",systemImage:"arrow.clockwise.circle")
                Text("공유 중지를 누르면 다음 시작에도 공유가 꺼져 있습니다. 자동 실행 해제는 설치 도구의 --disable을 사용하세요.")
                    .font(.caption).foregroundStyle(.secondary)
            } else {
                Toggle("로그인 시 실행", isOn: Binding(get: { login }, set: { value in
                    do {
                        if value { try SMAppService.mainApp.register() }
                        else { try SMAppService.mainApp.unregister() }
                        error = ""
                    } catch { self.error = "시스템 설정에서 로그인 항목을 확인하세요." }
                    login = SMAppService.mainApp.status == .enabled
                }))
            }
            if !error.isEmpty { Text(error).foregroundStyle(.orange) }
        }
    }
}

private struct UsageDiagnostics:View {
    @Environment(\.dismiss) private var dismiss
    @State private var busy=false
    @State private var summary="이 Mac에서만 조회합니다."
    private func check(_ mode:String=""){
        busy=true
        DispatchQueue.global(qos:.utility).async {
            let result=UsageMeter.collect(mode)
            let message:String
            if result["error"] != nil {
                message="실패 · Python 설치 및 기존 설정과 백업의 일치 여부를 확인하세요."
            } else if !mode.isEmpty {
                message="설정 변경 완료 · 새 Claude Code 세션에서 적용됩니다."
            } else {
                message=[("claude","Claude Code"),("codex","Codex"),("grok","Grok")].map{ id,name in
                    let row=result[id] as? Packet ?? [:]
                    let states=["auth":"로그인 필요","missing":"CLI 없음","timeout":"시간 초과",
                                "hook":"수집기 연결 필요","waiting":"첫 표본 대기","old":"표본 만료",
                                "unsupported":"한도 미제공","error":"조회 실패"]
                    var value=states[row["state"] as? String ?? ""] ?? "한도 미확인"
                    if let limits=row["windows"] as? [Packet], !limits.isEmpty {value="한도 수신"}
                    if row["tokens"] != nil {value=row["planState"] as? String=="unsupported" ? "최근 세션 수신 · 요금제 미지원" : "최근 세션 수신"}
                    if row["contextTokens"] != nil && (row["windows"] as? [Packet])?.isEmpty==true {value="컨텍스트 수신"}
                    return name+"   ·   "+value
                }.joined(separator:"\n")
            }
            DispatchQueue.main.async {summary=message;busy=false}
        }
    }
    var body:some View {
        VStack(alignment:.leading,spacing:14){
            Text("AI 연결 진단").font(.headline)
            Text(summary).lineSpacing(6).frame(minHeight:68)
            Button(busy ? "확인 중…" : "지금 진단"){check()}.disabled(busy)
            Divider()
            Text("Claude Code 상태 표시줄").bold()
            Text("단독 모드는 기존 명령을 백업하고 Coredoit만 실행합니다. 함께 사용은 기존 명령에도 입력을 전달합니다.").fixedSize(horizontal:false,vertical:true)
            HStack {
                Button("단독 설치"){check("standalone")}
                Button("함께 사용"){check("install")}
                Button("기존 설정 복원"){check("restore")}
            }.disabled(busy)
            HStack {Spacer();Button("닫기"){dismiss()}.disabled(busy)}
        }.padding(22).frame(width:390)
    }
}

private struct RemotePermissions: View {
    @ObservedObject var input: RemoteInput

    var body: some View {
        DashboardCard {
            HStack {
                Label("원격 입력", systemImage: "keyboard").font(.headline)
                if input.connected && input.trusted {
                    Text("이번 연결만").font(.callout).foregroundStyle(.secondary)
                }
                Spacer()
                if input.pointer || input.keyboard {
                    Button(role: .destructive) { input.stop() } label: {
                        Label("즉시 중지", systemImage: "stop.fill")
                    }.buttonStyle(.borderedProminent).tint(.red)
                } else if !input.trusted {
                    Button("손쉬운 사용 설정") {
                        let key = kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String
                        _ = AXIsProcessTrustedWithOptions([key: true] as CFDictionary)
                    }
                }
            }
            if input.trusted && input.connected {
                HStack(spacing: 16) {
                    Toggle("마우스", isOn: Binding(get: { input.pointer }, set: {
                        input.grant(mouse: $0, keys: input.keyboard)
                    }))
                    Divider().frame(height: 20)
                    Toggle("키보드", isOn: Binding(get: { input.keyboard }, set: {
                        input.grant(mouse: input.pointer, keys: $0)
                    }))
                }.toggleStyle(.switch).tint(.green)
            } else {
                Text(input.trusted ? "태블릿 연결 후 허용할 수 있습니다." : "손쉬운 사용 승인 후 입력을 개별 허용하세요.")
                    .font(.callout).foregroundStyle(.secondary)
            }
        }
    }
}
