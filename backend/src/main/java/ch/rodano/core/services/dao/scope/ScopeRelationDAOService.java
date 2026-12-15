package ch.rodano.core.services.dao.scope;

import java.util.List;

import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.scope.ScopeRelation;

public interface ScopeRelationDAOService {
	/**
	 * Find a scope relation by primary key without date or scope removal filtering.
	 * @param pk the relation primary key
	 * @return the relation, or {@code null} if absent
	 */
	ScopeRelation getScopeRelationByPk(Long pk);

	/**
	 * Find a relation whose start is before now and whose end is absent or after now.
	 * Scope removal and default-parent flags are not checked.
	 * @param scopePk the child scope primary key
	 * @param parentPk the parent scope primary key
	 * @return the active relation, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple relations match
	 */
	ScopeRelation getActiveScopeRelation(Long scopePk, Long parentPk);

	/**
	 * Find all parent relations of a scope, including past and future relations.
	 * @param scopePk the child scope primary key
	 * @return the relations, or an empty list
	 */
	List<ScopeRelation> getParentRelations(Long scopePk);

	/**
	 * Find all child relations of a parent scope, including past and future relations.
	 * @param parentPk the parent scope primary key
	 * @return the relations, or an empty list
	 */
	List<ScopeRelation> getChildrenRelations(Long parentPk);

	/**
	 * Create or update a scope relation without applying BLL hierarchy constraints.
	 * @param relation the relation to persist
	 * @param context the database action context
	 * @param rationale the persistence rationale
	 */
	void saveScopeRelation(ScopeRelation relation, DatabaseActionContext context, String rationale);

	/**
	 * Permanently delete a scope relation row.
	 * @param relation the relation to delete
	 */
	void deleteScopeRelation(ScopeRelation relation);

	/**
	 * Find relations where a scope is either the child or the parent, regardless of dates or scope removal.
	 * @param scopePk the scope primary key
	 * @return the relations, or an empty list
	 */
	List<ScopeRelation> getScopeRelations(Long scopePk);
}
