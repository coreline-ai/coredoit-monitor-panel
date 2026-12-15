import Foundation
import Combine

// Interactive USB smoke test. No permanent credentials or controller permissions.
@main struct Smoke {
    static func main(){
        let agent=Agent(ephemeral:true)
        let status=agent.$status.sink { value in print(value);fflush(stdout) }
        let pending=agent.$pending.sink { value in
            if !value.isEmpty {print("Verify both codes, then type the displayed code: \(value)");fflush(stdout)}
        }
        agent.lan=CommandLine.arguments.contains("--lan")
        agent.start()
        DispatchQueue.global().async {
            while let line=readLine() {
                DispatchQueue.main.async {
                    if line=="invite" { agent.invite(); print("Invitation open");fflush(stdout) }
                    else if !line.isEmpty && line==agent.pending {agent.approve()}
                    else if line=="stop" {agent.stop();exit(0)}
                }
            }
            DispatchQueue.main.async {agent.stop();exit(0)}
        }
        withExtendedLifetime((status,pending)){
            RunLoop.main.run(until:Date().addingTimeInterval(1800))
        }
        agent.stop()
    }
}
