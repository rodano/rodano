package ch.rodano.core.services.dao.scope;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.function.Function;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.ScopeAuditTrail;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.scope.Scope;
import ch.rodano.core.model.scope.ScopeSearch;

public interface ScopeDAOService {
	/**
	 * Read all scopes, including removed scopes.
	 * @return all persisted scopes, or an empty list
	 */
	List<Scope> getAllScopes();

	/**
	 * Find scopes of a configured model, including removed scopes.
	 * @param scopeModelId the scope model identifier
	 * @return the matching scopes, or an empty list
	 */
	List<Scope> getAllScopesByScopeModelId(String scopeModelId);

	/**
	 * Find the scope with no parent relation rows, regardless of removal state.
	 * @return the root scope, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple scopes have no parent relations
	 */
	Scope getRootScope();

	/**
	 * Find a scope by primary key, including removed scopes.
	 * @param pk the scope primary key
	 * @return the scope, or {@code null} if absent
	 */
	Scope getScopeByPk(Long pk);

	/**
	 * Find scopes by primary keys, including removed scopes.
	 * @param pks the primary keys; an empty collection yields an empty list
	 * @return the matching scopes, without placeholders for missing keys
	 */
	List<Scope> getScopesByPks(Collection<Long> pks);

	/**
	 * Find a scope by code, including removed scopes.
	 * @param code the scope code
	 * @return the scope, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple scopes match
	 */
	Scope getScopeByCode(String code);

	/**
	 * Find scopes by codes, including removed scopes.
	 * @param codes the scope codes; an empty collection yields an empty list
	 * @return the matching scopes, or an empty list
	 */
	List<Scope> getScopesByCodes(Collection<String> codes);

	/**
	 * Find a scope by its stable identifier, including removed scopes.
	 * @param id the scope identifier
	 * @return the scope, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple scopes match
	 */
	Scope getScopeById(String id);

	/**
	 * Find scopes by stable identifiers, including removed scopes.
	 * @param ids the identifiers; an empty collection yields an empty list
	 * @return the matching scopes, or an empty list
	 */
	List<Scope> getScopesByIds(Collection<String> ids);

	/**
	 * Find non-removed virtual scopes.
	 * @return the virtual scopes, or an empty list
	 */
	List<Scope> getVirtualScopes();

	/**
	 * Find non-removed scopes of a configured model.
	 * @param scopeModelId the scope model identifier
	 * @return the matching scopes, or an empty list
	 */
	List<Scope> getScopesByScopeModelId(String scopeModelId);

	/**
	 * Count non-removed scopes of a configured model.
	 * @param scopeModelId the scope model identifier
	 * @return the number of matching scopes, including zero
	 */
	Integer getScopesByScopeModelIdCount(String scopeModelId);

	/**
	 * Find non-removed scopes of selected models that are selected ancestors themselves or currently enabled descendants.
	 * Descendant paths must have no removed ancestor; virtual paths bypass date bounds.
	 * @param scopeModelIds the permitted models; an empty collection yields an empty list
	 * @param ancestorPks the selected ancestors; an empty collection yields an empty list
	 * @return the distinct matching scopes
	 */
	List<Scope> getScopesByScopeModelIdHavingAncestor(Collection<String> scopeModelIds, Collection<Long> ancestorPks);

	/**
	 * Find non-removed descendants on paths without removed ancestors, regardless of relation dates.
	 * @param scopePk the ancestor scope primary key
	 * @return the distinct descendants, or an empty list
	 */
	List<Scope> getDescendants(Long scopePk);

	/**
	 * Find non-removed descendants of a model on paths without removed ancestors, regardless of relation dates.
	 * @param scopePk the ancestor scope primary key
	 * @param scopeModelId the descendant model identifier
	 * @return the distinct descendants, or an empty list
	 */
	List<Scope> getDescendants(Long scopePk, String scopeModelId);

	/**
	 * Find non-removed descendants of a model on paths whose start is before now and end is absent or after now.
	 * Paths through removed ancestors are included; virtual paths use the same date checks as other paths.
	 * @param scopePk the ancestor scope primary key
	 * @param scopeModelId the descendant model identifier
	 * @return the distinct descendants, or an empty list
	 */
	List<Scope> getAllEnabledDescendants(Long scopePk, String scopeModelId);

	/**
	 * Find non-removed descendants of a model on paths without removed ancestors.
	 * Path starts must precede now; virtual paths bypass the end-date check.
	 * @param scopePk the ancestor scope primary key
	 * @param scopeModelId the descendant model identifier
	 * @return the distinct descendants, or an empty list
	 */
	List<Scope> getEnabledDescendants(Long scopePk, String scopeModelId);

	/**
	 * Find non-removed descendants on paths whose start is before now and end is absent or after now.
	 * Paths through removed ancestors are included; virtual paths use the same date checks as other paths.
	 * @param scopePk the ancestor scope primary key
	 * @return the distinct descendants, or an empty list
	 */
	List<Scope> getAllEnabledDescendants(Long scopePk);

	/**
	 * Find non-removed descendants on paths without removed ancestors that are active now or virtual.
	 * Non-virtual paths require a start before now and an absent end or end after now.
	 * @param scopePk the ancestor scope primary key
	 * @return the distinct descendants, or an empty list
	 */
	List<Scope> getEnabledDescendants(Long scopePk);

	/**
	 * Count enabled non-removed descendants of a model on paths without removed ancestors.
	 * Path starts must precede now; virtual paths bypass the end-date check.
	 * @param scopeModelId the descendant model identifier
	 * @param scopePk the ancestor scope primary key
	 * @return the distinct descendant count, including zero
	 */
	Integer getEnabledDescendantsByScopeModelIdCount(String scopeModelId, Long scopePk);

	/**
	 * Count enabled non-removed descendants of a model for each ancestor, using the single-ancestor count criteria.
	 * @param scopeModelId the descendant model identifier
	 * @param scopePks the ancestor primary keys; an empty collection yields an empty map
	 * @return counts by ancestor primary key, including zero for ancestors with no matches
	 */
	Map<Long, Integer> getEnabledDescendantsByScopeModelIdCount(String scopeModelId, Collection<Long> scopePks);

	/**
	 * Find non-removed ancestors on paths without removed ancestors, regardless of relation dates.
	 * @param scopePk the descendant scope primary key
	 * @return the distinct ancestors, or an empty list
	 */
	List<Scope> getAncestors(Long scopePk);

	/**
	 * Find non-removed ancestors on paths without removed ancestors that are active now or virtual.
	 * Non-virtual paths require a start before now and an absent end or end after now.
	 * @param scopePk the descendant scope primary key
	 * @return the distinct ancestors, or an empty list
	 */
	List<Scope> getEnabledAncestors(Long scopePk);

	/**
	 * Find non-removed ancestors reached by default-parent paths, regardless of dates or removed intermediate ancestors.
	 * @param scopePk the descendant scope primary key
	 * @return the distinct default ancestors, or an empty list
	 */
	List<Scope> getDefaultAncestors(Long scopePk);

	/**
	 * Check whether a default-parent path contains a removed ancestor, regardless of relation dates.
	 * @param scopePk the descendant scope primary key
	 * @return whether any default path has the ancestor-removed flag
	 */
	boolean hasRemovedDefaultAncestor(Long scopePk);

	/**
	 * Check for an ancestor path without filtering relation dates or removal flags.
	 * @param scopePk the descendant scope primary key
	 * @param potentialAncestorPk the candidate ancestor primary key
	 * @return whether an ancestor path exists
	 */
	boolean isDescendantOf(Long scopePk, Long potentialAncestorPk);

	/**
	 * Find non-removed ancestors reached by virtual paths, regardless of dates or removed intermediate ancestors.
	 * @param scopePk the descendant scope primary key
	 * @return the distinct virtual ancestors, or an empty list
	 */
	List<Scope> getVirtualAncestors(Long scopePk);

	/**
	 * Check for a path without removed ancestors that is active now or virtual.
	 * Non-virtual paths require a start before now and an absent end or end after now.
	 * @param scopePk the descendant scope primary key
	 * @param potentialAncestorPk the candidate ancestor primary key
	 * @return whether a matching path exists; the descendant's own removal flag is not checked
	 */
	boolean isDescendantOfEnabled(Long scopePk, Long potentialAncestorPk);

	/**
	 * Create or update a scope, assigning a stable identifier if needed and recording changes in its audit trail.
	 * @param scope the scope to persist
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void saveScope(Scope scope, DatabaseActionContext context, String rationale);

	/**
	 * Mark a scope as removed without cascading to descendants or deleting its row.
	 * @param scope the scope to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void removeScope(Scope scope, DatabaseActionContext context, String rationale);

	/**
	 * Clear a scope's removal flag and record the restoration in its audit trail.
	 * @param scope the scope to restore
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void restoreScope(Scope scope, DatabaseActionContext context, String rationale);

	/**
	 * Read scope audit snapshots in chronological order.
	 * @param scope the audited scope
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<ScopeAuditTrail> getAuditTrails(Scope scope, Optional<Timeframe> timeframe, Optional<Long> actorPk);

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the timeframe.
	 * @param scope the audited scope
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	NavigableSet<ScopeAuditTrail> getAuditTrailsForProperty(Scope scope, Optional<Timeframe> timeframe, Function<ScopeAuditTrail, Object> property);

	/**
	 * Read snapshots where the selected property values differ from the preceding snapshot within the timeframe.
	 * @param scope the audited scope
	 * @param timeframe optional exclusive date bounds
	 * @param properties the property value extractors
	 * @return the ordered change snapshots; an empty set when no properties are selected
	 */
	NavigableSet<ScopeAuditTrail> getAuditTrailsForProperties(Scope scope, Optional<Timeframe> timeframe, List<Function<ScopeAuditTrail, Object>> properties);

	/**
	 * Search scopes using the supplied hierarchy, removal, model, ordering and pagination criteria.
	 * @param search the scope search criteria
	 * @return a page of matching scopes with pagination metadata
	 */
	PagedResult<Scope> search(ScopeSearch search);
}
