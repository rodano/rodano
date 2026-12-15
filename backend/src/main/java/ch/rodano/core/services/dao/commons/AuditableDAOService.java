package ch.rodano.core.services.dao.commons;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.ResultQuery;
import org.jooq.Table;
import org.jooq.UpdatableRecord;
import org.jooq.impl.DSL;

import ch.rodano.core.model.audit.AuditTrail;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.common.AuditableObject;
import ch.rodano.core.model.event.Timeframe;
import ch.rodano.core.model.jooqutils.AuditRecord;
import ch.rodano.core.model.jooqutils.AuditTable;
import ch.rodano.core.model.user.User;
import ch.rodano.core.services.bll.study.StudyService;
import ch.rodano.core.services.dao.strategy.DAOStrategy;

public abstract class AuditableDAOService<U extends AuditableObject, V extends AuditTrail, R extends Record, S extends UpdatableRecord<S> & AuditRecord> extends AbstractDAOService<U, R> {

	public AuditableDAOService(
		final DSLContext create,
		final DAOStrategy strategy,
		final StudyService studyService
	) {
		super(create, strategy, studyService);
	}

	/**
	 * Identify the class used to map audit snapshots.
	 * @return the audit snapshot class
	 */
	protected abstract Class<V> getEntityAuditClass();

	/**
	 * Identify the table storing audit snapshots for the entity.
	 * @param <T> the table type exposing audit columns
	 * @return the audit table
	 */
	protected abstract <T extends Table<S> & AuditTable> T getAuditTable();

	/**
	 * Read audit snapshots in chronological order, breaking timestamp ties by audit primary key.
	 * @param o the audited object
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	public NavigableSet<V> getAuditTrails(final U o, final Optional<Timeframe> timeframe, final Optional<Long> actorPk) {
		final var table = getAuditTable();

		final List<Condition> conditions = new ArrayList<>();
		//add trailed object condition
		conditions.add(table.AUDIT_OBJECT_FK().eq(o.getPk()));

		//add user/robot condition
		actorPk.ifPresent(actorFk -> {
			conditions.add(table.AUDIT_USER_FK().eq(actorFk).or(table.AUDIT_ROBOT_FK().eq(actorFk)));
		});

		//add timeframe condition
		timeframe.ifPresent(tf -> {
			tf.startDate().ifPresent(startDate -> {
				conditions.add(table.AUDIT_DATETIME().greaterThan(startDate));
			});
			tf.stopDate().ifPresent(stopDate -> {
				conditions.add(table.AUDIT_DATETIME().lessThan(stopDate));
			});
		});

		final ResultQuery<S> query = create.selectFrom(table).where(conditions).orderBy(table.AUDIT_DATETIME(), table.PK());
		final var auditTrails = strategy.find(table, query, getEntityAuditClass());
		return new TreeSet<V>(auditTrails);
	}

	/**
	 * Fetch audit snapshots for several objects in a single query.
	 *
	 * @param os the objects to audit; an empty collection yields an empty map
	 * @param timeframe optional exclusive date bounds
	 * @return chronologically ordered snapshots by object primary key, omitting objects with no snapshots
	 */
	public Map<Long, NavigableSet<V>> getAuditTrails(final Collection<U> os, final Optional<Timeframe> timeframe) {
		if(os.isEmpty()) {
			return Collections.emptyMap();
		}

		final var pks = os.stream().map(AuditableObject::getPk).toList();
		final var table = getAuditTable();

		final List<Condition> conditions = new ArrayList<>();
		conditions.add(table.AUDIT_OBJECT_FK().in(pks));
		timeframe.ifPresent(tf -> {
			tf.startDate().ifPresent(startDate -> {
				conditions.add(table.AUDIT_DATETIME().greaterThan(startDate));
			});
			tf.stopDate().ifPresent(stopDate -> {
				conditions.add(table.AUDIT_DATETIME().lessThan(stopDate));
			});
		});

		final ResultQuery<S> query = create.selectFrom(table).where(conditions).orderBy(table.AUDIT_OBJECT_FK(), table.AUDIT_DATETIME(), table.PK());
		final var auditTrails = strategy.find(table, query, getEntityAuditClass());

		//group by object pk, sorting each group the same way getAuditTrails(U, ...) does
		return auditTrails.stream().collect(Collectors.groupingBy(AuditTrail::getAuditObjectFk, Collectors.toCollection(TreeSet::new)));
	}

	/**
	 * Retain snapshots where the selected property values change within the requested timeframe.
	 * The first snapshot is retained when at least one property is selected, even when its values are null.
	 * @param o the audited object
	 * @param timeframe optional exclusive date bounds, applied before detecting changes
	 * @param properties the property value extractors
	 * @return the ordered change snapshots; an empty set when no properties are selected
	 */
	public NavigableSet<V> getAuditTrailsForProperties(
		final U o,
		final Optional<Timeframe> timeframe,
		final List<Function<V, Object>> properties
	) {
		final var auditTrails = getAuditTrails(o, timeframe, Optional.empty());
		return filterAuditTrailsForProperties(auditTrails, properties);
	}

	/**
	 * Fetch property-change snapshots for several objects in one query, retaining each object's first snapshot.
	 *
	 * @param os the objects to audit; an empty collection yields an empty map
	 * @param timeframe optional exclusive date bounds, applied before detecting changes
	 * @param property the property value extractor
	 * @return ordered change snapshots by object primary key, omitting objects with no snapshots
	 */
	public Map<Long, NavigableSet<V>> getAuditTrailsForProperty(
		final Collection<U> os,
		final Optional<Timeframe> timeframe,
		final Function<V, Object> property
	) {
		final var auditTrailsByObjectFk = getAuditTrails(os, timeframe);

		final Map<Long, NavigableSet<V>> filteredAuditTrailsByObjectFk = new HashMap<>();
		for(final var entry : auditTrailsByObjectFk.entrySet()) {
			filteredAuditTrailsByObjectFk.put(entry.getKey(), filterAuditTrailsForProperties(entry.getValue(), Collections.singletonList(property)));
		}
		return filteredAuditTrailsByObjectFk;
	}

	private NavigableSet<V> filterAuditTrailsForProperties(final NavigableSet<V> auditTrails, final List<Function<V, Object>> properties) {
		List<Object> propertyValues = new ArrayList<>();
		final var filterAuditTrails = new TreeSet<V>();
		for(final V auditTrail : auditTrails) {
			final List<Object> newPropertyValues = properties.stream().map(f -> f.apply(auditTrail)).toList();
			if(!newPropertyValues.equals(propertyValues)) {
				filterAuditTrails.add(auditTrail);
				propertyValues = newPropertyValues;
			}
		}

		return filterAuditTrails;
	}

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the timeframe.
	 * @param o the audited object
	 * @param timeframe optional exclusive date bounds, applied before detecting changes
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	public NavigableSet<V> getAuditTrailsForProperty(final U o, final Optional<Timeframe> timeframe, final Function<V, Object> property) {
		return getAuditTrailsForProperties(o, timeframe, Collections.singletonList(property));
	}

	@Override
	protected void audit(
		final U o,
		final DatabaseActionContext context,
		final String rationale
	) {
		//this is a hack, we create the audit trail record directly from the object
		//this works because almost all fields are the same
		final var auditTrail = create.newRecord(getAuditTable(), o);
		//we just need to adjust some columns in the code below
		//remove object pk
		auditTrail.setValue(DSL.field("pk"), null);
		auditTrail.setAuditObjectFk(o.getPk());
		auditTrail.setAuditActionFk(context.auditAction().getPk());
		auditTrail.setAuditDatetime(context.auditAction().getDate());
		auditTrail.setAuditContext(rationale);
		auditTrail.setAuditActor(context.getActorName());
		final var actor = context.actor();
		actor.ifPresent(a -> {
			if(a instanceof User) {
				auditTrail.setAuditUserFk(a.getPk());
			}
			else {
				auditTrail.setAuditRobotFk(a.getPk());
			}
		});

		//store the record
		//no need to use the strategy here, because we don't care about the cache
		auditTrail.store();

		// Log
		logger.trace("{} has been audited", o.getClass().getSimpleName());
	}
}
