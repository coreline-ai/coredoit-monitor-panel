import AppKit

// Disposable local document. Publish only counters, never the typed content.
final class CheckWindow:NSWindow {
    let field=NSTextView(frame:NSRect(x:15,y:15,width:730,height:330))
    let status=NSTextField(labelWithString:"")
    let path=Bundle.main.bundleURL.deletingLastPathComponent().appendingPathComponent("guard-pad.state")
    let expected=String(repeating:"123",count:400)
    var armed=false, stopped=false
    func sample() {
        let count=field.string.utf16.count
        let focused=isKeyWindow && NSApp.isActive && firstResponder === field
        let inside=field.frame.insetBy(dx:8,dy:8).contains(mouseLocationOutsideOfEventStream)
        let valid=focused && inside && field.selectedRange()==NSRange(location:count,length:0)
            && expected.hasPrefix(field.string)
        if count==0 && valid {stopped=false}
        if armed && !valid { stopped=true }
        if valid && !stopped {armed=true}
        let state=stopped ? "STOP" : armed ? "READY" : "WAIT"
        let value="\(state) \(count)"
        status.stringValue="\(value) / 1200     Focus \(focused)    Inside \(inside)"
        try? Data(value.utf8).write(to:path,options:.atomic)
    }
    override func resignKey(){if armed {stopped=true};super.resignKey();sample()}
    func show(){
        title="Coredoit · USB input check"
        center()
        level = .floating
        status.frame=NSRect(x:15,y:352,width:730,height:33)
        status.font = .monospacedSystemFont(ofSize:18,weight:.medium)
        field.isRichText=false
        field.font = .monospacedSystemFont(ofSize:12,weight:.regular)
        field.isAutomaticTextReplacementEnabled=false
        contentView!.addSubview(status)
        contentView!.addSubview(field)
        makeKeyAndOrderFront(nil)
        makeFirstResponder(field)
        NSApp.activate(ignoringOtherApps:true)
        Timer.scheduledTimer(withTimeInterval:0.05,repeats:true){[self] _ in sample()}
    }
}
let app=NSApplication.shared
app.setActivationPolicy(.regular)
let window=CheckWindow(contentRect:NSRect(x:0,y:0,width:760,height:400),styleMask:[.titled,.closable],backing:.buffered,defer:false)
window.isReleasedWhenClosed=false
DispatchQueue.main.asyncAfter(deadline:.now()+0.7){window.show()}
app.run()
