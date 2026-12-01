package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * What a stage between prepare and finalise does. It must be safe to repeat from its start, and it must look at
 * {@code stop} between batches.
 */
public interface StageWork {

    void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop) throws Exception;
}
