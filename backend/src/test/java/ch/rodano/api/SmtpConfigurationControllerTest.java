package ch.rodano.api;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import ch.rodano.api.mail.SmtpConfigurationDTO;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TransactionalControllerTest;

@SpringTestConfiguration
public class SmtpConfigurationControllerTest extends TransactionalControllerTest {
	@Autowired
	private JavaMailSenderImpl mailSender;

	@Test
	@DisplayName("Administrators can read only the non-secret effective SMTP settings")
	public void readsSmtpConfiguration() {
		final var properties = mailSender.getJavaMailProperties();
		final var expected = new SmtpConfigurationDTO(
			mailSender.getHost(),
			mailSender.getPort(),
			Optional.ofNullable(mailSender.getUsername()).orElse(""),
			Boolean.parseBoolean(String.valueOf(properties.get("mail.smtp.auth"))),
			Boolean.parseBoolean(String.valueOf(properties.get("mail.smtp.starttls.enable"))),
			studyService.getStudy().getEmail()
		);
		final var response = client.get().uri("/mails/smtp-configuration").exchange().expectStatus().isOk();
		response.expectBody(SmtpConfigurationDTO.class).isEqualTo(expected);
		response.expectBody()
			.jsonPath("$.password").doesNotExist()
			.jsonPath("$.smtpPassword").doesNotExist()
			.jsonPath("$.length()").isEqualTo(6);
	}

	@Test
	@DisplayName("Non-administrators cannot read SMTP configuration")
	public void rejectsNonAdministrators() {
		authenticate(investigatorOnStudyEmail);
		client.get().uri("/mails/smtp-configuration").exchange().expectStatus().isUnauthorized();
	}

	@Test
	@DisplayName("Anonymous visitors cannot read SMTP configuration")
	public void rejectsAnonymousVisitors() {
		token = Optional.empty();
		client.get().uri("/mails/smtp-configuration").exchange().expectStatus().isUnauthorized();
	}
}
