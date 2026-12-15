package ch.rodano.core.services.dao.user;

import java.util.NavigableSet;
import java.util.Optional;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.UserAuditTrail;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.user.User;
import ch.rodano.core.model.user.UserSearch;

public interface UserDAOService {
	/**
	 * Create or update a user and record changes in the audit trail.
	 * @param user the user to persist
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void saveUser(User user, DatabaseActionContext context, String rationale);

	/**
	 * Mark a user as removed without changing activation or session state.
	 * @param user the user to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void removeUser(User user, DatabaseActionContext context, String rationale);

	/**
	 * Clear a user's removal flag without changing activation or session state.
	 * @param user the user to restore
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void restoreUser(User user, DatabaseActionContext context, String rationale);

	/**
	 * Find a user using a case-insensitive SQL LIKE match on the current email, including removed users.
	 * @param email the email address or SQL LIKE pattern
	 * @return the user, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple users match
	 */
	User getUserByEmail(String email);

	/**
	 * Find a user using a case-insensitive SQL LIKE match on the pending email, including removed users.
	 * @param pendingEmail the pending email address or SQL LIKE pattern
	 * @return the user, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple users match
	 */
	User getUserByPendingEmail(String pendingEmail);

	/**
	 * Find a user by activation code, including removed users; code expiry is not checked.
	 * @param activationCode the activation code
	 * @return the user, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple users match
	 */
	User getUserByActivationCode(String activationCode);

	/**
	 * Find a user by email verification code, including removed users; code expiry is not checked.
	 * @param verificationCode the email verification code
	 * @return the user, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple users match
	 */
	User getUserByVerificationCode(String verificationCode);

	/**
	 * Find a user by recovery code, including removed users; code expiry is not checked.
	 * @param recoveryCode the recovery code
	 * @return the user, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple users match
	 */
	User getUserByRecoveryCode(String recoveryCode);

	/**
	 * Find a user by password reset code, including removed users; code expiry is not checked.
	 * @param resetCode the password reset code
	 * @return the user, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple users match
	 */
	User getUserByResetCode(String resetCode);

	/**
	 * Find a user by primary key, including removed users.
	 * @param pk the user primary key
	 * @return the user, or {@code null} if absent
	 */
	User getUserByPk(Long pk);

	/**
	 * Search users with at least one role using the supplied filters, ordering and pagination.
	 * @param search the user and role criteria, including whether removed users are included
	 * @return a page of distinct users with pagination metadata
	 */
	PagedResult<User> search(UserSearch search);

	/**
	 * Read user audit snapshots in chronological order.
	 * @param user the audited user
	 * @param empty optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<UserAuditTrail> getAuditTrails(User user, Optional<Timeframe> empty, Optional<Long> actorPk);
}
