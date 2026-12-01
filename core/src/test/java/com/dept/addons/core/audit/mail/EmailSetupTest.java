package com.dept.addons.core.audit.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class EmailSetupTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private MailFixtures mail;

    @BeforeEach
    void repository() throws Exception {
        mail = new MailFixtures(context);
    }

    @Test
    void everythingInPlaceMeansReady() throws Exception {
        EmailSetup setup = mail.ready();
        EmailSetup.Readiness readiness = setup.check();
        assertTrue(readiness.ready, readiness.problems.toString());
        assertEquals("[example.com]", readiness.allowedDomains.toString());
        assertTrue(setup.gateway() != null);
    }

    @Test
    void everyMissingPieceIsNamed() {
        EmailSetup.Readiness readiness = mail.setup(false, false, false).check();
        assertFalse(readiness.ready);
        assertEquals(5, readiness.problems.size(), readiness.problems.toString());
        assertTrue(readiness.problems.get(0).contains("switched off"));
        assertTrue(readiness.problems.get(1).contains("email.enabled"));
        assertTrue(readiness.problems.get(2).contains("email.allowedDomains"));
        assertTrue(readiness.problems.get(3).contains("Day CQ Mail Service"));
        assertTrue(readiness.problems.get(4).contains("not synced"));
    }

    @Test
    void aMailServiceWithoutAnHtmlGatewayCannotSend() throws Exception {
        org.mockito.Mockito.when(mail.mailService.getGateway(org.apache.commons.mail.HtmlEmail.class)).thenReturn(null);
        EmailSetup setup = mail.ready();
        assertNull(setup.gateway());
        assertEquals(1, setup.check().problems.size());
    }

    @Test
    void withoutAnyConfiguredValueNothingMayBeSent() {
        context.runMode("author");
        context.registerInjectActivateService(new com.dept.addons.core.audit.AuditStatus());
        EmailSetup setup = context.registerInjectActivateService(new EmailSetup());
        assertTrue(setup.allowedDomains().isEmpty());
        assertFalse(setup.check().ready);
    }
}
