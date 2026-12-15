package ch.rodano.api;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.api.mail.MailAttachmentDTO;
import ch.rodano.api.mail.MailDTO;
import ch.rodano.core.model.mail.Mail;
import ch.rodano.core.model.mail.MailAttachment;
import ch.rodano.core.model.mail.MailOrigin;
import ch.rodano.core.model.mail.MailStatus;
import ch.rodano.core.services.bll.mail.MailService;
import ch.rodano.core.services.dao.mail.MailAttachmentDAOService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class MailControllerTest extends TransactionalControllerTest {
	@Autowired
	private MailService mailService;
	@Autowired
	private MailAttachmentDAOService attachmentDAOService;

	private Mail createMail(final String subject) {
		final var mail = new Mail();
		mail.setSender("sender@example.org");
		mail.setRecipients(Set.of("recipient@example.org"));
		mail.setSubject(subject);
		mail.setTextBody("Mail API test body");
		mail.setHtmlBody("<p>Mail API test body</p>");
		mail.setOrigin(MailOrigin.SYSTEM);
		mail.setIntent("MAIL_API_TEST");
		return mailService.createMail(mail, context, TEST_RATIONALE);
	}

	@Test
	@DisplayName("Authorized mail searches filter, sort and page results and expose persisted mail details")
	public void searchesAndReadsMails() {
		final var first = createMail("Mail search Alpha");
		final var second = createMail("Mail search Beta");
		createMail("Unrelated subject");
		authenticate(adminOnStudyEmail);
		final var result = client.get().uri(uri -> uri.path("/mails")
			.queryParam("origin", "SYSTEM").queryParam("status", "PENDING")
			.queryParam("intent", "MAIL_API_TEST").queryParam("sender", studyService.getStudy().getEmail())
			.queryParam("recipient", "recipient@example.org").queryParam("fullText", "Mail search")
			.queryParam("sortBy", "subject").queryParam("orderAscending", false)
			.queryParam("pageSize", 1).queryParam("pageIndex", 0).build())
			.exchange().expectStatus().isOk()
			.expectBody(new ParameterizedTypeReference<PagedResult<MailDTO>>() {}).returnResult().getResponseBody();
		assertEquals(2, result.getPaging().total());
		assertEquals(List.of(second.getPk()), result.getObjects().stream().map(MailDTO::getPk).toList());
		final var dto = get("/mails/" + first.getPk(), MailDTO.class);
		assertEquals(first.getSubject(), dto.getSubject());
		assertEquals(first.getTextBody(), dto.getTextBody());
		assertEquals(first.getHtmlBody(), dto.getHtmlBody());
		assertEquals(first.getSender(), dto.getSender());
		assertEquals(first.getRecipients(), dto.getRecipients());
		assertEquals(MailStatus.PENDING, dto.getStatus());
		assertEquals(MailOrigin.SYSTEM, dto.getOrigin());
		assertEquals("MAIL_API_TEST", dto.getIntent());
		assertTrue(dto.getAttachments().isEmpty());
	}

	@Test
	@DisplayName("Mail attachment lists and mail details expose stored attachment metadata")
	public void readsMailAttachments() {
		final var mail = createMail("Attachment mail");
		final byte[] content = { 0, 1, -1, 42 };
		final var attachment = new MailAttachment();
		attachment.setMailFk(mail.getPk());
		attachment.setFilename("report.bin");
		attachment.setContent(content);
		attachmentDAOService.saveMailAttachment(attachment, context, TEST_RATIONALE);
		authenticate(adminOnStudyEmail);
		final var attachments = get("/mails/" + mail.getPk() + "/attachments", new ParameterizedTypeReference<List<MailAttachmentDTO>>() {});
		assertEquals(1, attachments.size());
		assertEquals(attachment.getPk(), attachments.getFirst().getPk());
		assertEquals("report.bin", attachments.getFirst().getFilename());
		final var dto = get("/mails/" + mail.getPk(), MailDTO.class);
		assertEquals(attachment.getPk(), dto.getAttachments().getFirst().getPk());
		assertEquals(attachment.getFilename(), dto.getAttachments().getFirst().getFilename());
		assertEquals(attachments.getFirst().getDate(), dto.getAttachments().getFirst().getDate());
	}

	@Test
	@DisplayName("Pending mails can be canceled together and queued again for transmission")
	public void cancelsAndResendsMails() {
		final var first = createMail("First cancellation mail");
		final var second = createMail("Second cancellation mail");
		final var retained = createMail("Retained mail");
		authenticate(adminOnStudyEmail);
		client.post().uri("/mails/cancel?mailPks={first}&mailPks={second}&mailPks={first}", first.getPk(), second.getPk(), first.getPk())
			.exchange().expectStatus().isAccepted();
		assertEquals(MailStatus.CANCELED, get("/mails/" + first.getPk(), MailDTO.class).getStatus());
		assertEquals(MailStatus.CANCELED, get("/mails/" + second.getPk(), MailDTO.class).getStatus());
		assertEquals(MailStatus.PENDING, get("/mails/" + retained.getPk(), MailDTO.class).getStatus());
		client.post().uri("/mails/resend?mailPks={first}&mailPks={second}", first.getPk(), second.getPk()).exchange().expectStatus().isAccepted();
		assertEquals(MailStatus.PENDING, get("/mails/" + first.getPk(), MailDTO.class).getStatus());
		assertEquals(MailStatus.PENDING, get("/mails/" + second.getPk(), MailDTO.class).getStatus());
	}

	@Test
	@DisplayName("A nonpending mail prevents cancellation of the entire requested batch")
	public void rejectsBatchWithNonpendingMail() {
		final var pending = createMail("Pending mail");
		final var sent = createMail("Sent mail");
		sent.setStatus(MailStatus.SENT);
		mailService.saveMail(sent, context, TEST_RATIONALE);
		authenticate(adminOnStudyEmail);
		client.post().uri("/mails/cancel?mailPks={pending}&mailPks={sent}", pending.getPk(), sent.getPk()).exchange().expectStatus().isEqualTo(409);
		assertEquals(MailStatus.PENDING, get("/mails/" + pending.getPk(), MailDTO.class).getStatus());
		assertEquals(MailStatus.SENT, get("/mails/" + sent.getPk(), MailDTO.class).getStatus());
	}

	@Test
	@DisplayName("An unknown mail prevents cancellation of other requested mails")
	public void rejectsBatchWithUnknownMail() {
		final var pending = createMail("Pending mail");
		authenticate(adminOnStudyEmail);
		client.post().uri("/mails/cancel?mailPks={pending}&mailPks={unknown}", pending.getPk(), Long.MAX_VALUE).exchange().expectStatus().isNotFound();
		assertEquals(MailStatus.PENDING, get("/mails/" + pending.getPk(), MailDTO.class).getStatus());
	}

	@Test
	@DisplayName("An empty cancellation list leaves pending mails unchanged")
	public void acceptsEmptyCancellationList() {
		final var pending = createMail("Pending mail");
		authenticate(adminOnStudyEmail);
		client.post().uri("/mails/cancel?mailPks=").exchange().expectStatus().isAccepted();
		assertEquals(MailStatus.PENDING, get("/mails/" + pending.getPk(), MailDTO.class).getStatus());
	}

	@Test
	@DisplayName("Cancellation requires the mail identifier request parameter")
	public void requiresCancellationParameter() {
		authenticate(adminOnStudyEmail);
		client.post().uri("/mails/cancel").exchange().expectStatus().isBadRequest();
	}

	@Test
	@DisplayName("Roles without mail-management permission cannot read mail bodies, search mails, or cancel transmission")
	public void restrictsMailManagement() {
		final var mail = createMail("Restricted mail");
		authenticate(investigatorOnStudyEmail);
		client.get().uri("/mails").exchange().expectStatus().isUnauthorized();
		client.get().uri("/mails/{mailPk}", mail.getPk()).exchange().expectStatus().isUnauthorized();
		client.get().uri("/mails/{mailPk}/attachments", mail.getPk()).exchange().expectStatus().isUnauthorized();
		client.post().uri("/mails/cancel?mailPks={mailPk}", mail.getPk()).exchange().expectStatus().isUnauthorized();
		authenticate(adminOnStudyEmail);
		assertEquals(MailStatus.PENDING, get("/mails/" + mail.getPk(), MailDTO.class).getStatus());
	}

	@Test
	@DisplayName("Unknown mail identifiers return not found")
	public void handlesUnknownMail() {
		authenticate(adminOnStudyEmail);
		client.get().uri("/mails/{mailPk}", Long.MAX_VALUE).exchange().expectStatus().isNotFound();
		client.post().uri("/mails/cancel?mailPks={mailPk}", Long.MAX_VALUE).exchange().expectStatus().isNotFound();
	}
}
