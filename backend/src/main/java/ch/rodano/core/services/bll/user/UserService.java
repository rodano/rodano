package ch.rodano.core.services.bll.user;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.configuration.model.profile.Profile;
import ch.rodano.core.model.actor.Actor;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.exception.InvalidOneUseCodeException;
import ch.rodano.core.model.resource.Resource;
import ch.rodano.core.model.role.Role;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.user.User;
import ch.rodano.core.model.user.UserSearch;

public interface UserService {

	int PENDING_EMAIL_EXPIRY_LIMIT_IN_DAYS = 7;

	/**
	 * Get a user by primary key.
	 * @param userPk the user primary key
	 * @return the matching user, or {@code null} when no user matches
	 */
	User getUserByPk(Long userPk);

	/**
	 * Find a user by the current email address.
	 * @param email the current email address
	 * @return the matching user, or {@code null} when no user matches
	 */
	User getUserByEmail(String email);

	/**
	 * Find a user by an email address awaiting verification.
	 * @param pendingEmail the pending email address
	 * @return the matching user, or {@code null} when no user matches
	 */
	User getUserByPendingEmail(String pendingEmail);

	/**
	 * Find a user by an email verification code.
	 * @param verificationCode the one-use verification code
	 * @return the matching user, or {@code null} when no user has this code
	 */
	User getUserByVerificationCode(String verificationCode);

	/**
	 * Find a user by an account recovery code.
	 * @param recoveryCode the recovery code
	 * @return the matching user, or {@code null} when no user matches
	 */
	User getUserByRecoveryCode(String recoveryCode);

	/**
	 * Create a new user
	 *
	 * @param user       The user object
	 * @param profile
	 * @param roleScope
	 * @param contextURL The context URL for user activation link construction
	 * @param context    Database action context
	 * @return New user
	 */
	User createUser(
		User user,
		Profile profile,
		Scope roleScope,
		String contextURL,
		DatabaseActionContext context
	);

	/**
	 * Save user
	 * @param user      The user object
	 * @param context   Database action context
	 * @param rationale The rationale for the operation
	 */
	void saveUser(User user, DatabaseActionContext context, String rationale);

	/**
	 * Deactivate and logically remove a user, revoking all existing sessions.
	 * @param user the user to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void deleteUser(User user, DatabaseActionContext context, String rationale);

	/**
	 * Restore a removed user and activate the account.
	 * @param user the user to restore
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void restoreUser(User user, DatabaseActionContext context, String rationale);

	/**
	 * Fetch the users to which the current user has rights and using the given predicate
	 * @param search     The predicate for the user search
	 * @param actor         The actor
	 * @return              A collection of users
	 */
	PagedResult<User> search(UserSearch search, Actor actor, List<Role> roles);

	/**
	 * Check that an e-mail is available, i.e. that it is not used by a user
	 * @param email
	 */
	void checkEmailCanBeUsed(String email);

	/**
	 * Promote the pending email address and clear verification metadata, attributing the change to the user.
	 * @param verificationCode the one-use verification code
	 * @param context the database action context
	 * @throws InvalidOneUseCodeException if no user has the supplied code
	 */
	void verifyUserEmail(String verificationCode, DatabaseActionContext context);

	// TODO 2FA
	//void enableTwoStep(User user) throws WrongDataConditionException;

	//void disableTwoStep(User user) throws WrongDataConditionException;

	/**
	 * Resolve the user associated with a resource.
	 * @param resource the resource to resolve
	 * @return the associated user
	 */
	User getUser(Resource resource);

	/**
	 * Resolve the user assigned to a role.
	 * @param role the user role to resolve
	 * @return the associated user
	 */
	User getUser(Role role);

	/**
	 * Export the users in a CSV file
	 *
	 * @param out        The output stream where the CSV will be written
	 * @param search  The predicate for the user search
	 * @param actor      The actor
	 * @param roles      The actor roles
	 * @param languages  The languages
	 */
	void exportUsers(OutputStream out, UserSearch search, Actor actor, List<Role> roles, String[] languages) throws IOException;
}
