package com.dept.addons.core.audit.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.day.cq.mailer.MailingException;
import com.dept.addons.core.audit.run.EmailState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.settings.AuditSettings;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.mail.internet.InternetAddress;
import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.MultiPartEmail;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** On a real repository (in memory). The mail service is the only thing replaced. */
@ExtendWith(AemContextExtension.class)
class SummaryDeliveryTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private MailFixtures mail;

    @BeforeEach
    void repository() throws Exception {
        mail = new MailFixtures(context);
    }

    private void deliver(EmailSetup setup, String id) {
        new SummaryDelivery(setup, text -> text.replace("<", "&lt;"), Clock.systemUTC()).deliver(mail.resolver(), id);
    }

    private String requested(AuditSettings frozen) throws Exception {
        String id = mail.reportedRun(frozen);
        request(id);
        return id;
    }

    private void request(String id) throws Exception {
        RunStore.recordEmail(mail.resolver(), id, EmailState.REQUESTED, "Waiting.", 0, Instant.now());
    }

    /**
     * A part of the message, read before the mail service builds it (the platform API jar cannot build one: it leaves out
     * classes of the mail runtime).
     */
    private static Object field(HtmlEmail email, Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(email);
    }

    @Test
    void theSummaryIsSentAsTextWithoutAnyAttachmentToTheFrozenAddresses() throws Exception {
        EmailSetup setup = mail.ready();
        String id = requested(MailFixtures.emailing("a@example.com", "b@example.com"));
        deliver(setup, id);
        assertEquals(1, mail.sent.size());
        HtmlEmail email = mail.sent.get(0);
        List<String> to = new ArrayList<String>();
        for (InternetAddress address : email.getToAddresses()) {
            to.add(address.getAddress());
        }
        assertEquals(Arrays.asList("a@example.com", "b@example.com"), to);
        assertEquals("Component Audit summary: brand-a", email.getSubject());
        assertEquals(SummaryDelivery.CONNECT_TIMEOUT_MS, email.getSocketConnectionTimeout());
        assertEquals(SummaryDelivery.SOCKET_TIMEOUT_MS, email.getSocketTimeout());
        assertNull(field(email, MultiPartEmail.class, "container"), "nothing is attached");
        for (String part : new String[] {"html", "text"}) {
            String body = (String) field(email, HtmlEmail.class, part);
            assertTrue(body.contains("12.5%") && body.contains("Overall health") && body.contains("Reports"), body);
            assertTrue(!body.contains(".xlsx") && !body.contains("technical detail") && !body.contains("/var/"), body);
        }
        assertEquals(EmailState.SENT, mail.run(id).getEmailState());
        assertEquals("Emailed to 2 addresses.", mail.run(id).getEmailMessage());
        assertEquals(2, mail.run(id).getEmailRecipientCount());
    }

    @Test
    void anEmailIsSentOnlyOnce() throws Exception {
        EmailSetup setup = mail.ready();
        String id = requested(MailFixtures.emailing("a@example.com"));
        deliver(setup, id);
        deliver(setup, id);
        assertEquals(1, mail.sent.size());
        assertEquals(EmailState.SENT, mail.run(id).getEmailState());
    }

    @Test
    void aRunNobodyAskedToEmailIsLeftAlone() throws Exception {
        EmailSetup setup = mail.ready();
        String id = mail.reportedRun(MailFixtures.emailing("a@example.com"));
        deliver(setup, id);
        deliver(setup, "no-such-run");
        verify(mail.gateway, never()).send(any());
        assertEquals(null, mail.run(id).getEmailState());
    }

    private void refused(EmailSetup setup, String id, String why) {
        deliver(setup, id);
        verify(mail.gateway, never()).send(any());
        assertEquals(EmailState.FAILED, mail.run(id).getEmailState());
        assertTrue(mail.run(id).getEmailMessage().contains(why), mail.run(id).getEmailMessage());
    }

    @Test
    void withoutASummaryNothingIsSent() throws Exception {
        EmailSetup setup = mail.ready();
        String id = mail.succeededRun(MailFixtures.emailing("a@example.com"));
        request(id);
        refused(setup, id, "summary of this run is missing");
    }

    @Test
    void settingsThatDoNotAllowEmailAreObeyed() throws Exception {
        EmailSetup setup = mail.ready();
        AuditSettings frozen = MailFixtures.emailing("a@example.com");
        frozen.emailEnabled = false;
        refused(setup, requested(frozen), "not allowed in the settings");
    }

    @Test
    void theEnvironmentIsCheckedAgainWhenSending() throws Exception {
        mail.syncModel();
        EmailSetup setup = mail.setup(true, false, true, "example.com");
        refused(setup, requested(MailFixtures.emailing("a@example.com")), "email.enabled");
    }

    @Test
    void anAddressWhoseDomainIsNoLongerAllowedIsLeftOut() throws Exception {
        EmailSetup setup = mail.ready();
        String id = requested(MailFixtures.emailing("a@example.com", "b@gone.com"));
        deliver(setup, id);
        assertEquals(1, mail.sent.get(0).getToAddresses().size());
        assertEquals("Emailed to 1 address. Left out because their domain is not allowed: 1.", mail.run(id).getEmailMessage());
    }

    @Test
    void whenNoDomainIsAllowedAnyMoreNothingIsSent() throws Exception {
        EmailSetup setup = mail.ready();
        refused(setup, requested(MailFixtures.emailing("b@gone.com")), "allowed email domain");
    }

    @Test
    void aMailServerThatRefusesIsRecordedWithoutItsAnswerAndNotTriedAgain() throws Exception {
        EmailSetup setup = mail.ready();
        String id = requested(MailFixtures.emailing("a@example.com"));
        doThrow(new MailingException(new IllegalStateException("550 a@example.com unknown"))).when(mail.gateway).send(any());
        deliver(setup, id);
        deliver(setup, id);
        verify(mail.gateway).send(any());
        assertEquals(EmailState.FAILED, mail.run(id).getEmailState());
        assertTrue(mail.run(id).getEmailMessage().startsWith("Email not delivered"));
        assertTrue(!mail.run(id).getEmailMessage().contains("@"), "no addresses or server answers for people");
        assertEquals(com.dept.addons.core.audit.run.RunState.SUCCEEDED, mail.run(id).getState());
    }

    @Test
    void errorsAreDescribedForTheLogWithoutAddresses() {
        String described = Failures.describe(new MailingException(new IllegalStateException("550 <jane@example.com>\r\nunknown")));
        assertTrue(described.contains("j***@example.com") && described.contains("MailingException"), described);
        assertTrue(!described.contains("jane") && !described.contains("\n"), described);
    }
}
