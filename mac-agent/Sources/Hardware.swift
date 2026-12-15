import AppKit
import DiskArbitration
import IOKit
import Metal

enum Hardware {
    static func cores(_ level:Int)->Int? {
        var count:Int32=0, size=4
        guard sysctlbyname("hw.perflevel\(level).physicalcpu",&count,&size,nil,0)==0,count>0 else {return nil}
        return Int(count)
    }
    static let gpu=MTLCreateSystemDefaultDevice()?.name
    static func utilization()->Int? {
        let device=IOServiceGetMatchingService(kIOMainPortDefault,IOServiceMatching("IOAccelerator"))
        guard device != 0 else {return nil}
        defer {IOObjectRelease(device)}
        guard let stats=IORegistryEntryCreateCFProperty(device,"PerformanceStatistics" as CFString,nil,0)?.takeRetainedValue() as? Packet,
              let value=stats["Device Utilization %"] as? Int,(0...100).contains(value) else {return nil}
        return value
    }
    private static let diskSession=DASessionCreate(nil)
    static func disk(_ url:URL)->String? {
        guard let session=diskSession,let d=DADiskCreateFromVolumePath(nil,session,url as CFURL),
              let whole=DADiskCopyWholeDisk(d),let name=DADiskGetBSDName(whole) else {return nil}
        return String(cString:name)
    }
    static func counters(_ disk:String)->(Int64,Int64)? {
        var entry=IOServiceGetMatchingService(kIOMainPortDefault,IOBSDNameMatching(kIOMainPortDefault,0,disk))
        guard entry != 0 else {return nil}
        defer {IOObjectRelease(entry)}
        for _ in 0..<16 {
            if IOObjectConformsTo(entry,"IOBlockStorageDriver") != 0,
               let stats=IORegistryEntryCreateCFProperty(entry,"Statistics" as CFString,nil,0)?.takeRetainedValue() as? Packet,
               let read=stats["Bytes (Read)"] as? Int64,let write=stats["Bytes (Write)"] as? Int64 {
                return (read,write)
            }
            var parent:io_registry_entry_t=0
            guard IORegistryEntryGetParentEntry(entry,kIOServicePlane,&parent)==KERN_SUCCESS else {break}
            IOObjectRelease(entry)
            entry=parent
        }
        return nil
    }
    static func icon(_ image:NSImage?)->String? {
        guard let image,let rep=NSBitmapImageRep(bitmapDataPlanes:nil,pixelsWide:36,pixelsHigh:36,bitsPerSample:8,samplesPerPixel:4,hasAlpha:true,isPlanar:false,colorSpaceName:.deviceRGB,bytesPerRow:0,bitsPerPixel:0),
              let context=NSGraphicsContext(bitmapImageRep:rep) else {return nil}
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current=context
        image.draw(in:NSRect(x:0,y:0,width:36,height:36))
        NSGraphicsContext.restoreGraphicsState()
        guard let data=rep.representation(using:.png,properties:[:]),data.count<5200 else {return nil}
        return data.base64EncodedString()
    }
}
