import Foundation
import os

/// Reads this app's memory use the same way iOS judges it (phys_footprint).
enum MemoryMonitor {
    static func footprintMB() -> Double {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        let kr = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return kr == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : 0
    }

    /// How much more memory iOS will let this app use before it is killed.
    static func availableMB() -> Double {
        Double(os_proc_available_memory()) / 1_048_576
    }
}
