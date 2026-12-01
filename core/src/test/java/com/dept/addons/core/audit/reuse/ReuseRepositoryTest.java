package com.dept.addons.core.audit.reuse;

import static com.dept.addons.core.audit.reuse.ReuseRuns.build;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.content.ContentFixtures;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** On a real repository, where properties and files of a run record are both child resources. */
@ExtendWith(AemContextExtension.class)
class ReuseRepositoryTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    @Test
    void keptDataIsStoredAndReadBack() throws IOException {
        ContentFixtures repository = new ContentFixtures(context);
        repository.component("/apps/mysite/components/hero", "componentGroup", "Content");
        repository.file("/apps/mysite/components/hero/hero.html", "<div></div>");
        repository.page("/content/mysite/en", "sling:resourceType", "mysite/components/page");
        repository.node("/content/mysite/en/jcr:content/hero", "sling:resourceType", "mysite/components/hero");
        repository.commit();
        ReuseRuns runs = new ReuseRuns(repository);
        String source = runs.read(build(AuditRequest.builder(AuditFocus.COMPLETE, "a").project("mysite")
                .contentRoot("/content/mysite/en")));
        assertNotNull(runs.resolver.getResource("/var/dept-addons/audit/runs/" + source + "/reuse-data/facts.json.gz"));
        for (AuditFocus focus : new AuditFocus[] {AuditFocus.COMPONENT_USAGE, AuditFocus.CODE_HEALTH}) {
            AuditRequest.Builder builder = AuditRequest.builder(focus, "a").project("mysite");
            if (focus.readsContent()) {
                builder.contentRoot("/content/mysite/en");
            }
            AuditRequest request = build(builder);
            assertEquals(runs.comparable(runs.read(request)), runs.comparable(runs.derive(request, source)), focus.getId());
        }
    }
}
