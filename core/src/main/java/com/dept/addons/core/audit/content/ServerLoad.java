package com.dept.addons.core.audit.content;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;

/** How busy the Java virtual machine is. An interface, so the pauses can be tested. */
public interface ServerLoad {

    /** The load average of the last minute per processor; negative when the platform does not tell. */
    double loadPerProcessor();

    /**
     * The share of the largest possible heap that holds long-lived objects, 0 to 1; negative when unknown. Newly allocated
     * objects are left out: their space fills up and is freed all the time on a healthy server.
     */
    double heapInUse();

    /** What the JDK's management beans report. */
    ServerLoad JVM = new ServerLoad() {
        @Override
        public double loadPerProcessor() {
            OperatingSystemMXBean system = ManagementFactory.getOperatingSystemMXBean();
            double load = system.getSystemLoadAverage();
            return load < 0 ? -1 : load / Math.max(1, system.getAvailableProcessors());
        }

        @Override
        public double heapInUse() {
            MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            long limit = heap.getMax() > 0 ? heap.getMax() : heap.getCommitted();
            long longLived = -1;
            for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
                String name = pool.getName();
                if (pool.getType() == MemoryType.HEAP && (name.contains("Old Gen") || name.contains("Tenured"))) {
                    longLived = Math.max(0, longLived) + pool.getUsage().getUsed();
                }
            }
            // a collector without generations has no such pool: the whole heap is then the only measure
            long used = longLived < 0 ? heap.getUsed() : longLived;
            return limit <= 0 ? -1 : (double) used / limit;
        }
    };
}
