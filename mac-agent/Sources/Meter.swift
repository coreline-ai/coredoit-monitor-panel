import Foundation
import IOKit.ps
import AppKit

final class Meter {
    private var counters=[String:(Int64,Int64,Double)]()
    private var icons=[String:String]()
    private var previous:[(Int64,Int64)]=[]
    private var traffic:(Int64,Int64,TimeInterval)?
    private var slow=Packet()
    private var top:[String]=[]
    private var topCPU:[String]=[]
    private var appTicks=[pid_t:UInt64]()
    private var sampleAt:TimeInterval=0
    private let info=ProcessInfo.processInfo
    private let host=mach_host_self()
    deinit {mach_port_deallocate(mach_task_self_,host)}

    private func load()->[Int] {
        var count:mach_msg_type_number_t=0, cpus:UInt32=0
        var values:processor_info_array_t?
        guard host_processor_info(host,PROCESSOR_CPU_LOAD_INFO,&cpus,&values,&count)==KERN_SUCCESS,
              let ptr=values else {return []}
        defer {vm_deallocate(mach_task_self_,vm_address_t(bitPattern:ptr),vm_size_t(count)*4)}
        var result=[Int]()
        var current=[(Int64,Int64)]()
        for i in 0..<Int(cpus) {
            let ticks=(0..<4).map{Int64(UInt32(bitPattern:ptr[4*i+$0]))}
            let total=ticks.reduce(0,+)
            let busy=total-ticks[Int(CPU_STATE_IDLE)]
            current.append((total,busy))
            if i<previous.count {
                let dt=total-previous[i].0, db=busy-previous[i].1
                if dt>0 && db>=0 && db<=dt { result.append(Int(100*db/dt)) }
            }
        }
        previous=current
        return result.count==current.count ? result : []
    }

    static func interfaces(_ visit:(ifaddrs)->Void) {
        var list:UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list)==0,let head=list else {return}
        defer {freeifaddrs(head)}
        var cursor=list
        while let current=cursor {
            let line=current.pointee
            cursor=line.ifa_next
            if line.ifa_flags & UInt32(IFF_UP) != 0 && String(cString:line.ifa_name).hasPrefix("en") { visit(line) }
        }
    }
    static func address()->String {
        var ip=""
        interfaces { line in
            guard ip.isEmpty,let address=line.ifa_addr,address.pointee.sa_family==AF_INET else {return}
            var buffer=[CChar](repeating:0,count:Int(INET_ADDRSTRLEN))
            if getnameinfo(address,socklen_t(address.pointee.sa_len),&buffer,socklen_t(buffer.count),nil,0,NI_NUMERICHOST)==0 {
                ip=String(cString:buffer)
            }
        }
        return ip
    }
    private func rates(_ m:inout Packet) {
        var rx:Int64=0,tx:Int64=0
        Self.interfaces { line in
            guard line.ifa_addr?.pointee.sa_family==UInt8(AF_LINK),let raw=line.ifa_data else {return}
            let d=raw.assumingMemoryBound(to:if_data.self).pointee
            rx+=Int64(d.ifi_ibytes)
            tx+=Int64(d.ifi_obytes)
        }
        let now=info.systemUptime
        defer {traffic=(rx,tx,now)}
        guard let (a,b,t)=traffic,now-t>0.1,now-t<12,rx>=a,tx>=b else {return}
        m["down"]=Int(Double(rx-a)/(now-t))
        m["up"]=Int(Double(tx-b)/(now-t))
    }
    private func memory(_ m:inout Packet) {
        var vm=vm_statistics64()
        var size=mach_msg_type_number_t(MemoryLayout.size(ofValue:vm)/4)
        let rc=withUnsafeMutablePointer(to:&vm) { ptr in
            ptr.withMemoryRebound(to:integer_t.self,capacity:Int(size)) {
                host_statistics64(host,HOST_VM_INFO64,$0,&size)
            }
        }
        if rc==KERN_SUCCESS {
            let pages=UInt64(vm.internal_page_count)+UInt64(vm.wire_count)+UInt64(vm.compressor_page_count)
            let bytes=(pages-min(pages,UInt64(vm.purgeable_count)))*UInt64(vm_page_size)
            m["ram"]=min(100,Int(bytes*100/info.physicalMemory))
        }
        var swap=xsw_usage()
        var len=MemoryLayout.size(ofValue:swap)
        if sysctlbyname("vm.swapusage",&swap,&len,nil,0)==0 {m["swap"]=swap.xsu_used}
        var level:Int32=0
        len=4
        if sysctlbyname("kern.memorystatus_vm_pressure_level",&level,&len,nil,0)==0 {
            m["pressure"]=[1:"정상",2:"주의",4:"위험"][Int(level)]
        }
    }

    private func refresh(){
        func name(_ id:String)->String? {
            var bytes=[CChar](repeating:0,count:256)
            var len=bytes.count
            guard sysctlbyname(id,&bytes,&len,nil,0)==0 else {return nil}
            return String(cString:bytes)
        }
        slow["gpu"]=Hardware.gpu
        if let fast=Hardware.cores(0),let efficient=Hardware.cores(1) {
            slow["performance"]=fast
            slow["efficiency"]=efficient
        }
        slow["model"]=name("hw.model")
        slow["chip"]=name("machdep.cpu.brand_string")
        let v=info.operatingSystemVersion
        slow["os"]="macOS \(v.majorVersion).\(v.minorVersion).\(v.patchVersion)"
        slow["memoryGB"]=info.physicalMemory/(1024*1024*1024)
        let keys:Set<URLResourceKey>=[.volumeIsInternalKey,.volumeIsLocalKey,.volumeTotalCapacityKey,.volumeAvailableCapacityKey]
        let disks=FileManager.default.mountedVolumeURLs(includingResourceValuesForKeys:Array(keys),options:[.skipHiddenVolumes]) ?? []
        slow["volumes"]=disks.compactMap { url -> Packet? in
            guard let meta=try? url.resourceValues(forKeys:keys),meta.volumeIsLocal==true,
                  url.path=="/" || meta.volumeIsInternal==false,
                  let total=meta.volumeTotalCapacity,let free=meta.volumeAvailableCapacity,total>0 else {return nil}
            var disk:Packet=["external":url.path != "/","total":total,"free":free]
            disk["disk"]=Hardware.disk(url)
            return disk
        }
        if let blob=IOPSCopyPowerSourcesInfo()?.takeRetainedValue(),
           let sources=IOPSCopyPowerSourcesList(blob)?.takeRetainedValue() as? [CFTypeRef] {
            for source in sources {
                guard let values=IOPSGetPowerSourceDescription(blob,source)?.takeUnretainedValue() as? Packet,
                      values[kIOPSTypeKey] as? String==kIOPSInternalBatteryType else {continue}
                slow["battery"]=values[kIOPSCurrentCapacityKey]
                slow["charging"]=values[kIOPSIsChargingKey]
            }
        }
        let battery=IOServiceGetMatchingService(kIOMainPortDefault,IOServiceMatching("AppleSmartBattery"))
        if battery != 0 {
            slow["cycles"]=IORegistryEntryCreateCFProperty(battery,"CycleCount" as CFString,nil,0)?.takeRetainedValue() as? Int
            IOObjectRelease(battery)
        }
    }

    func snapshot(sequence:Int,apps:Bool)->Packet {
        if sequence%15==1 || slow.isEmpty {refresh()}
        var m=slow
        m["gpuLoad"]=Hardware.utilization()
        let stamp=info.systemUptime
        var next=[String:(Int64,Int64,Double)]()
        if let disks=slow["volumes"] as? [Packet] {
            m["volumes"]=disks.prefix(24).map { disk -> Packet in
                var item=disk
                guard let id=disk["disk"] as? String, let (r,w)=Hardware.counters(id) else {return item}
                next[id]=(r,w,stamp)
                if let (a,b,t)=counters[id],stamp-t>0.1,stamp-t<12,r>=a,w>=b {
                    item["read"]=Int(Double(r-a)/(stamp-t))
                    item["write"]=Int(Double(w-b)/(stamp-t))
                }
                return item
            }
        }
        counters=next
        let cores=load()
        if !cores.isEmpty {m["cores"]=cores;m["cpu"]=cores.reduce(0,+)/cores.count}
        memory(&m)
        rates(&m)
        m["thermal"]=["정상","따뜻함","높음","위험"].indices.contains(info.thermalState.rawValue) ?
            ["정상","따뜻함","높음","위험"][info.thermalState.rawValue] : "미지원"
        if apps {
            if sequence%10==1 || top.isEmpty {
                var ticks=[pid_t:UInt64]()
                let now=info.systemUptime
                let rows=NSWorkspace.shared.runningApplications.filter{$0.activationPolicy == .regular}
                    .compactMap { app -> (String,UInt64,Int?)? in
                        var usage=rusage_info_v2()
                        let rc=withUnsafeMutablePointer(to:&usage) { ptr in
                            ptr.withMemoryRebound(to:rusage_info_t?.self,capacity:1) {
                                proc_pid_rusage(app.processIdentifier,RUSAGE_INFO_V2,$0)
                            }
                        }
                        guard rc==0,let name=app.localizedName else {return nil}
                        let pid=app.processIdentifier
                        let total=usage.ri_user_time + usage.ri_system_time
                        ticks[pid]=total
                        var cpu:Int?
                        if let old=appTicks[pid],total>=old,now-sampleAt>1 {
                            cpu=Int(Double(total-old)/1e7/(now-sampleAt))
                        }
                        return (String(name.prefix(80)),usage.ri_phys_footprint,cpu)
                    }
                top=rows.sorted{$0.1>$1.1}.prefix(5).map{"\($0.0)  \($0.1/1048576) MiB"}
                topCPU=rows.compactMap { (name,_,percent) in percent.map{ (name,$0) } }
                    .sorted{$0.1>$1.1}.prefix(5).map{"\($0.0)  \($0.1)%"}
                icons.removeAll()
                for app in NSWorkspace.shared.runningApplications {
                    guard let name=app.localizedName,icons.count<10,
                          (top+topCPU).contains(where:{$0.hasPrefix(name+"  ")}) else {continue}
                    icons[name]=Hardware.icon(app.icon)
                }
                m["icons"]=icons
                appTicks=ticks
                sampleAt=now
            }
            m["apps"]=top
            m["appCPU"]=topCPU
        } else {icons.removeAll();top=[];topCPU=[];appTicks=[:]}
        return m
    }
}
