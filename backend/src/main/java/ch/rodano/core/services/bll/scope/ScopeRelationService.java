package ch.rodano.core.services.bll.scope;

import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ch.rodano.configuration.model.scope.ScopeModel;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.scope.ScopeRelation;

public interface ScopeRelationService {

	/**
	 * Get a scope relation by primary key.
	 * @param pk the relation primary key
	 * @return the matching relation, or {@code null} when no relation matches
	 */
	ScopeRelation getRelationByPk(Long pk);

	/**
	 * Get an active relation between two scopes
	 * @param scope     Child scope
	 * @param parent    Parent scope
	 * @return          Active relation between them
	 */
	ScopeRelation getActiveRelation(Scope scope, Scope parent);

	/**
	 * Save scope relation
	 *
	 * @param relation The relation
	 * @param context  The context
	 * @param rationale The rationale for the operation
	 */
	void saveScopeRelation(ScopeRelation relation, DatabaseActionContext context, String rationale);

	/**
	 * Add a parent to a scope
	 *
	 * @param scope   The scope
	 * @param parent  The parent
	 * @param context The context
	 * @param rationale The rationale for the operation
	 * @return          The new relation
	 */
	default ScopeRelation createRelation(
		final Scope scope,
		final Scope parent,
		final DatabaseActionContext context,
		final String rationale
	) {
		return createRelation(scope, parent, ZonedDateTime.now(), Optional.empty(), context, rationale);
	}

	/**
	 * Add a parent to a scope
	 *
	 * @param scope     The scope
	 * @param parent    The parent
	 * @param startDate The start date
	 * @param context   The context
	 * @param rationale The rationale for the operation
	 * @return          The new relation
	 */
	ScopeRelation createRelation(
		Scope scope,
		Scope parent,
		ZonedDateTime startDate,
		Optional<ZonedDateTime> endDate,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * End a scope relation at the supplied date and persist the change.
	 * @param relation the relation to end
	 * @param endDate the relation end date
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void endRelation(
		ScopeRelation relation,
		ZonedDateTime endDate,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Make a relation default
	 *
	 * @param relation  The relation
	 * @param context   The context
	 * @param rationale The rationale for the operation
	 */
	ScopeRelation makeDefault(
		ScopeRelation relation,
		DatabaseActionContext context,
		String rationale
	);

	/**
	 * Transfer a scope from one parent to another
	 *
	 * @param scope         Scope to transfer
	 * @param newParent     The new parent scope
	 * @param transferDate  Date at which the new relation will start and the old one will end
	 * @param context       The context
	 * @return              The new parent relation
	 */
	ScopeRelation transfer(
		Scope scope,
		Scope newParent,
		ZonedDateTime transferDate,
		DatabaseActionContext context
	);

	/**
	 * Get the scope's ancestors across all relation dates.
	 * @param scope the descendant scope
	 * @return the ancestor scopes
	 */
	List<Scope> getAncestors(Scope scope);

	/**
	 * Get the ancestors reached through default parent relations.
	 * @param scope the descendant scope
	 * @return the default ancestor scopes
	 */
	List<Scope> getDefaultAncestors(Scope scope);

	/**
	 * Get ancestors reached through currently enabled relations.
	 * @param scope the descendant scope
	 * @return the enabled ancestor scopes
	 */
	List<Scope> getEnabledAncestors(Scope scope);

	/**
	 * Get enabled ancestors of a selected scope model.
	 * @param scope the descendant scope
	 * @param scopeModel the ancestor model to include
	 * @return the matching enabled ancestors
	 */
	List<Scope> getEnabledAncestors(Scope scope, ScopeModel scopeModel);

	/**
	 * Resolve the parent referenced by a scope relation.
	 * @param scopeRelation the relation to resolve
	 * @return the parent scope
	 */
	Scope getParent(ScopeRelation scopeRelation);

	/**
	 * Get parents of a scope.
	 * @param scope Child scope
	 * @return      Scope's parents
	 */
	List<Scope> getParents(Scope scope);

	/**
	 * Get ALL the parents of a scope, even the removed ones.
	 * @param scope Child scope
	 * @return      Scope's parents
	 */
	List<Scope> getAllParents(Scope scope);

	/**
	 * Get nonremoved parents whose relations are enabled at a date.
	 * @param scope the child scope
	 * @param date the date at which relations must apply
	 * @return the enabled parent scopes
	 */
	List<Scope> getEnabledParents(Scope scope, ZonedDateTime date);

	/**
	 * Get the scope's default parent through its nonremoved default relation.
	 *
	 * @param scope Child scope
	 * @return Default parent scope
	 * @throws ScopeRelationException If the scope has no nonremoved default parent relation
	 */
	Scope getDefaultParent(Scope scope);

	/**
	 * Get all parent relations, including relations to removed parents.
	 * @param scope the child scope
	 * @return all parent relations
	 */
	List<ScopeRelation> getAllParentRelations(Scope scope);

	/**
	 * Get parent relations whose parent scopes are not removed.
	 * @param scope the child scope
	 * @return relations to nonremoved parents
	 */
	List<ScopeRelation> getNonRemovedParentRelations(Scope scope);

	/**
	 * Get relations to nonremoved parents enabled at a date; virtual relations are always enabled.
	 * @param scope the child scope
	 * @param date the date at which relations must apply
	 * @return the active parent relations
	 */
	List<ScopeRelation> getActiveParentRelations(Scope scope, ZonedDateTime date);

	/**
	 * Get the scope's nonremoved default parent relation.
	 *
	 * @param scope Child scope
	 * @return Default parent relation
	 * @throws ScopeRelationException If the scope has no nonremoved default parent relation
	 */
	ScopeRelation getDefaultParentRelation(Scope scope);

	/**
	 * Resolve the child referenced by a scope relation.
	 * @param scopeRelation the relation to resolve
	 * @return the child scope
	 */
	Scope getChild(ScopeRelation scopeRelation);

	/**
	 * Get the children of a scope.
	 * @param scope Parent scope
	 * @return      Scope's children
	 */
	List<Scope> getChildren(Scope scope);

	/**
	 * Get ALL the children of a scope, even the removed ones.
	 * @param scope Parent scope
	 * @return      Scope's children
	 */
	List<Scope> getAllChildren(Scope scope);

	/**
	 * Get the children whose relations are enabled at a specific date.
	 * @param scope Parent scope
	 * @param date  Date of the query
	 * @return      Scope's children whose relationships are enabled
	 */
	List<Scope> getEnabledChildren(Scope scope, ZonedDateTime date);

	/**
	 * Get all child relations, including relations to removed children.
	 * @param scope the parent scope
	 * @return the child relations
	 */
	List<ScopeRelation> getChildRelations(Scope scope);

	/**
	 * Get child relations whose child scopes are not removed.
	 * @param scope the parent scope
	 * @return relations to nonremoved children
	 */
	List<ScopeRelation> getNonRemovedChildRelations(Scope scope);

	/**
	 * Get relations to nonremoved children enabled at a date; virtual relations are always enabled.
	 * @param scope the parent scope
	 * @param date the date at which relations must apply
	 * @return the active child relations
	 */
	List<ScopeRelation> getActiveChildRelations(Scope scope, ZonedDateTime date);

	/**
	 * Get nonremoved descendants across all relation dates.
	 * @param scope the ancestor scope
	 * @return the nonremoved descendants
	 */
	List<Scope> getDescendants(Scope scope);

	/**
	 * Get nonremoved descendants of a model across all relation dates.
	 * @param scope the ancestor scope
	 * @param scopeModel the descendant model to include
	 * @return the matching nonremoved descendants
	 */
	List<Scope> getDescendants(Scope scope, ScopeModel scopeModel);

	/**
	 * Get nonremoved descendants reached through currently enabled relations.
	 * @param scope the ancestor scope
	 * @return the enabled nonremoved descendants
	 */
	List<Scope> getEnabledDescendants(Scope scope);

	/**
	 * Get nonremoved descendants of a model through currently enabled relations.
	 * @param scope the ancestor scope
	 * @param scopeModel the descendant model to include
	 * @return the matching enabled nonremoved descendants
	 */
	List<Scope> getEnabledDescendants(Scope scope, ScopeModel scopeModel);

	/**
	 * Get all the enabled descendants (even the removed ones)
	 * @param scope The parent scope
	 * @return descendants
	 */
	List<Scope> getAllEnabledDescendants(Scope scope);

	/**
	 * Get descendants of a model through enabled relations, including removed scopes.
	 * @param scope the ancestor scope
	 * @param scopeModel the descendant model to include
	 * @return the matching descendants, including removed scopes
	 */
	List<Scope> getAllEnabledDescendants(Scope scope, ScopeModel scopeModel);

	/**
	 * Collect all children of all parents, including removed scopes and the supplied scope itself.
	 * @param scope the scope whose parents to inspect
	 * @return the collected siblings; scopes may occur more than once through different parents
	 */
	List<Scope> getAllSiblings(Scope scope);

	/**
	 * Test whether scopes are identical or either is an ancestor of the other.
	 * @param scopePk the first scope primary key
	 * @param potentialRelatedScopePk the other scope primary key
	 * @return whether the scopes are identical or have an ancestor-descendant relation
	 */
	boolean areRelated(Long scopePk, Long potentialRelatedScopePk);

	/**
	 * Test whether a scope is an ancestor of another scope.
	 * @param scopePk the potential ancestor primary key
	 * @param potentialDescendantPk the potential descendant primary key
	 * @return whether the ancestor relation exists
	 */
	boolean isAncestorOf(Long scopePk, Long potentialDescendantPk);

	/**
	 * Test whether a scope is a currently enabled direct parent of a nonremoved child.
	 * @param scope the potential parent
	 * @param potentialChild the potential child
	 * @return whether the direct parent relation exists
	 */
	boolean isParentOf(Scope scope, Scope potentialChild);

	/**
	 * Test whether a nonremoved scope is a currently enabled direct child of another scope.
	 * @param scope the potential child
	 * @param potentialParent the potential parent
	 * @return whether the direct child relation exists
	 */
	boolean isChildOf(Scope scope, Scope potentialParent);

	/**
	 * Test whether a scope descends from another scope, across all relation dates.
	 * @param scopePk the potential descendant primary key
	 * @param potentialAncestorPk the potential ancestor primary key
	 * @return whether the descendant relation exists
	 */
	boolean isDescendantOf(Long scopePk, Long potentialAncestorPk);

	/**
	 * Test whether a scope descends from another through enabled relations.
	 * @param scopePk the potential descendant primary key
	 * @param potentialAncestorPk the potential ancestor primary key
	 * @return whether an enabled descendant relation exists
	 */
	boolean isDescendantOfEnabled(Long scopePk, Long potentialAncestorPk);

	/**
	 * Test whether a scope descends from any supplied ancestor through enabled relations.
	 * @param potentialAncestors the candidate ancestor scopes
	 * @param scope the potential descendant
	 * @return whether any candidate is an enabled ancestor
	 */
	boolean isDescendantOfEnabled(Collection<Scope> potentialAncestors, Scope scope);

	/**
	 * Find the shortest ascending or descending path between two scopes.
	 * @param scope the first scope
	 * @param otherScope the second scope
	 * @return the number of relations in the shortest path, or zero for the same scope
	 * @throws ScopeRelationException if neither scope is an ancestor of the other
	 */
	int getShortestDistanceBetween(Scope scope, Scope otherScope);

	/**
	 * Test whether a relation's parent is a virtual scope.
	 * @param relation the relation to inspect
	 * @return whether its parent scope is virtual
	 */
	boolean isVirtual(ScopeRelation relation);
}
