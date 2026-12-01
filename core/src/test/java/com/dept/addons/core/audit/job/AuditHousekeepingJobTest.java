package com.dept.addons.core.audit.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.run.StorageUsage;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Collections;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobBuilder;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

@ExtendWith(AemContextExtension.class)
class AuditHousekeepingJobTest {

    private final AemContext context = new AemContext();

    private StorageUsage cleanUp(Object... config) {
        context.runMode("author");
        AuditFixtures.repository(context);
        JobManager jobs = mock(JobManager.class);
        Mockito.when(jobs.createJob(AuditHousekeepingJob.TOPIC)).thenReturn(mock(JobBuilder.class, RETURNS_DEEP_STUBS));
        context.registerService(JobManager.class, jobs);
        context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", "true"));
        context.registerInjectActivateService(new AuditRuntime());
        AuditHousekeepingJob job = context.registerInjectActivateService(new AuditHousekeepingJob(), config);
        job.process(mock(Job.class), mock(JobExecutionContext.class, RETURNS_DEEP_STUBS));
        context.resourceResolver().refresh();
        return StorageUsage.read(context.resourceResolver());
    }

    @Test
    void theCleanUpRecordsTheStorageAndWarnsAbove200MbByDefault() {
        assertEquals(200L * 1024 * 1024, cleanUp().limitBytes);
    }

    @Test
    void theStorageWarningLimitIsConfigurable() {
        assertEquals(5L * 1024 * 1024, cleanUp("storageWarningMb", 5).limitBytes);
    }
}
