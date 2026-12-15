package ch.rodano.api;

import java.time.ZonedDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.rodano.core.model.mail.MailSearch;
import ch.rodano.core.model.user.User;
import ch.rodano.core.services.bll.mail.MailService;
import ch.rodano.core.services.bll.user.UserSecurityService;
import ch.rodano.core.services.bll.user.UserService;
import ch.rodano.test.SpringTestConfiguration;
import ch.rodano.test.TestHelperService;
import ch.rodano.test.TransactionalControllerTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringTestConfiguration
public class UserVerificationControllerTest extends TransactionalControllerTest {
	@Autowired
	private UserService userService;
	@Autowired
	private MailService mailService;
	@Autowired
	private TestHelperService testHelperService;

	private User createUser() {
		final var user = new User();
		user.setName("Verification account");
		user.setEmail("verification-account@example.org");
		user.setExternallyManaged(true);
		return userService.createUser(user, studyService.getStudy().getProfile("INVESTIGATOR"), testHelperService.createCenter(context), "https://example.org", context);
	}

	@Test
	@DisplayName("Email verification applies the pending address and consumes its one-use code without authentication")
	public void verifiesPendingEmail() {
		final var user = createUser();
		user.setPendingEmail("verified-account@example.org");
		user.setEmailModificationDate(ZonedDateTime.now());
		user.setEmailVerificationCode("valid-verification-code");
		userService.saveUser(user, context, TEST_RATIONALE);
		token = Optional.empty();
		client.post().uri("/users/email-verification/valid-verification-code").exchange().expectStatus().isNoContent();
		unitOfWorkService.clear();
		final var verified = userService.getUserByPk(user.getPk());
		assertEquals("verified-account@example.org", verified.getEmail());
		assertNull(verified.getPendingEmail());
		assertNull(verified.getEmailVerificationCode());
		assertNull(verified.getEmailModificationDate());
		client.post().uri("/users/email-verification/valid-verification-code").exchange().expectStatus().isNotFound();
	}

	@Test
	@DisplayName("Account recovery clears failed attempts and consumes its one-use code without authentication")
	public void recoversBlockedAccount() {
		final var user = createUser();
		user.setPasswordAttempts(UserSecurityService.PASSWORD_MAX_ATTEMPTS);
		user.setRecoveryCode("valid-recovery-code");
		userService.saveUser(user, context, TEST_RATIONALE);
		token = Optional.empty();
		client.post().uri("/users/account-recovery/valid-recovery-code").exchange().expectStatus().isNoContent();
		unitOfWorkService.clear();
		final var recovered = userService.getUserByPk(user.getPk());
		assertEquals(0, recovered.getPasswordAttempts());
		assertNull(recovered.getRecoveryCode());
		client.post().uri("/users/account-recovery/valid-recovery-code").exchange().expectStatus().isNotFound();
	}

	@Test
	@DisplayName("Verification resends send one mail to the pending address and reject immediate repeats")
	public void enforcesVerificationResendCooldown() {
		final var user = createUser();
		user.setPendingEmail("pending-account@example.org");
		user.setEmailModificationDate(ZonedDateTime.now());
		user.setEmailVerificationCode("resend-verification-code");
		userService.saveUser(user, context, TEST_RATIONALE);
		final var search = new MailSearch().setRecipient(Optional.of(user.getPendingEmail())).setIntent(Optional.of(MailService.EMAIL_VERIFICATION_INTENT));
		assertTrue(mailService.search(search).getObjects().isEmpty());
		client.post().uri("/users/{userPk}/resend-email-verification", user.getPk()).exchange().expectStatus().isNoContent();
		client.post().uri("/users/{userPk}/resend-email-verification", user.getPk()).exchange().expectStatus().isEqualTo(429);
		final var mails = mailService.search(search).getObjects();
		assertEquals(1, mails.size());
		assertTrue(mails.getFirst().getRecipients().contains(user.getPendingEmail()));
		assertTrue(mails.getFirst().getTextBody().contains("/email-verification/resend-verification-code"));
	}

	@Test
	@DisplayName("Activation resends require an inactive account and reject immediate repeats")
	public void enforcesActivationResendCooldown() {
		final var user = createUser();
		user.setActivated(false);
		userService.saveUser(user, context, TEST_RATIONALE);
		client.post().uri("/users/{userPk}/resend-account-activation", user.getPk()).exchange().expectStatus().isNoContent();
		client.post().uri("/users/{userPk}/resend-account-activation", user.getPk()).exchange().expectStatus().isEqualTo(429);
		final var mails = mailService.search(new MailSearch().setRecipient(Optional.of(user.getEmail())).setIntent(Optional.of(MailService.ACCOUNT_ACTIVATION_INTENT))).getObjects();
		assertEquals(1, mails.size());
		assertFalse(mails.getFirst().getTextBody().isBlank());
	}

	@Test
	@DisplayName("Accounts without pending changes and already activated accounts reject resend requests")
	public void rejectsUnneededResends() {
		final var user = createUser();
		assertTrue(user.isActivated());
		client.post().uri("/users/{userPk}/resend-email-verification", user.getPk()).exchange().expectStatus().isBadRequest();
		client.post().uri("/users/{userPk}/resend-account-activation", user.getPk()).exchange().expectStatus().isBadRequest();
	}

	@Test
	@DisplayName("Roles without write permission cannot resend verification or activation messages for protected users")
	public void rejectsUnauthorizedResends() {
		final var user = userService.getUserByEmail(adminOnStudyEmail);
		authenticate(investigatorOnStudyEmail);
		client.post().uri("/users/{userPk}/resend-email-verification", user.getPk()).exchange().expectStatus().isUnauthorized();
		client.post().uri("/users/{userPk}/resend-account-activation", user.getPk()).exchange().expectStatus().isUnauthorized();
	}
}
