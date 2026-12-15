package ch.rodano.core.services.bll.actor;

import java.util.List;
import java.util.Optional;

import ch.rodano.configuration.model.feature.FeatureStatic;
import ch.rodano.configuration.model.profile.Profile;
import ch.rodano.configuration.model.rights.FamilyAssignableParent;
import ch.rodano.configuration.model.rights.RightAssignable;
import ch.rodano.configuration.model.rights.Rights;
import ch.rodano.core.model.actor.Actor;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.role.Role;
import ch.rodano.core.model.scope.Scope;

public interface ActorService {

	/**
	 * Resolve the user or robot associated with a role.
	 * @param role the role to resolve
	 * @return the actor associated with the role
	 */
	Actor getActor(Role role);

	/**
	 * Get the actor's preferred language followed by the study default, without duplicates.
	 * @param actor the actor, or {@code null} to use only the study default
	 * @return language identifiers in fallback order
	 */
	String[] getLanguages(Actor actor);

	/**
	 * Combine the access timeframes of roles applicable to a scope, extending access to its full history.
	 * @param actor the actor requesting access
	 * @param scope the scope to access
	 * @param roles only the roles granting access to this scope, not all of the actor's roles
	 * @return the combined timeframe with an infinite start, or empty when no relation grants access
	 */
	Optional<Timeframe> getTimeframeForScope(Actor actor, Scope scope, List<Role> roles);

	/**
	 * Get the profiles of the actor's enabled roles.
	 * @param actor the actor whose roles to inspect
	 * @return the profiles, retaining one entry per matching role
	 */
	List<Profile> getActiveProfiles(Actor actor);

	/**
	 * Get the profiles of enabled roles applicable to a scope.
	 * @param actor the actor whose roles to inspect
	 * @param scope the scope over which roles must apply
	 * @return the profiles of the applicable roles
	 */
	List<Profile> getActiveProfiles(Actor actor, Scope scope);

	/**
	 * Get the scopes on which the actor holds enabled roles.
	 * @param actor the actor whose roles to inspect
	 * @return the role scopes
	 */
	List<Scope> getRootScopes(Actor actor);

	/**
	 * Get enabled role scopes for a profile.
	 * @param actor the actor whose roles to inspect
	 * @param profile the required profile
	 * @return the matching role scopes
	 */
	List<Scope> getRootScopes(Actor actor, Profile profile);

	/**
	 * Get enabled role scopes granting a static feature.
	 * @param actor the actor whose roles to inspect
	 * @param feature the required feature
	 * @return the matching role scopes
	 */
	List<Scope> getRootScopes(Actor actor, FeatureStatic feature);

	/**
	 * Get enabled role scopes granting a right on a configuration element.
	 * @param actor the actor whose roles to inspect
	 * @param rightAssignable the configuration element requiring access
	 * @param right the required right
	 * @return the matching role scopes
	 */
	List<Scope> getRootScopes(Actor actor, RightAssignable<?> rightAssignable, Rights right);

	/**
	 * Get enabled role scopes granting access to a configuration family.
	 * @param actor the actor whose roles to inspect
	 * @param familyAssignable the configuration family requiring access
	 * @return the matching role scopes
	 */
	List<Scope> getRootScopes(Actor actor, FamilyAssignableParent<?> familyAssignable);

	/**
	 * Select the highest scope model level among the actor's enabled role scopes.
	 * @param actor the actor whose roles to inspect
	 * @return a scope at the highest level, or empty when no role scope matches
	 */
	Optional<Scope> getRootScope(Actor actor);

	/**
	 * Select the highest enabled role scope for a profile.
	 * @param actor the actor whose roles to inspect
	 * @param profile the required profile
	 * @return a matching scope at the highest model level, or empty when none matches
	 */
	Optional<Scope> getRootScope(Actor actor, Profile profile);

	/**
	 * Select the highest enabled role scope granting a static feature.
	 * @param actor the actor whose roles to inspect
	 * @param feature the required feature
	 * @return a matching scope at the highest model level, or empty when none matches
	 */
	Optional<Scope> getRootScope(Actor actor, FeatureStatic feature);

	/**
	 * Select the highest enabled role scope granting a right on a configuration element.
	 * @param actor the actor whose roles to inspect
	 * @param rightAssignable the configuration element requiring access
	 * @param right the required right
	 * @return a matching scope at the highest model level, or empty when none matches
	 */
	Optional<Scope> getRootScope(Actor actor, RightAssignable<?> rightAssignable, Rights right);

	/**
	 * Select the highest enabled role scope granting access to a configuration family.
	 * @param actor the actor whose roles to inspect
	 * @param familyAssignable the configuration family requiring access
	 * @return a matching scope at the highest model level, or empty when none matches
	 */
	Optional<Scope> getRootScope(Actor actor, FamilyAssignableParent<?> familyAssignable);

}
