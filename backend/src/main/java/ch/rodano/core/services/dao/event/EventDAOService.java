package ch.rodano.core.services.dao.event;

import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.function.Function;

import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.audit.models.EventAuditTrail;
import ch.rodano.core.model.event.Event;
import ch.rodano.core.model.event.Timeframe;

public interface EventDAOService {
	/**
	 * Find an event by primary key, including removed events.
	 * @param pk the event primary key
	 * @return the event, or {@code null} if absent
	 */
	Event getEventByPk(Long pk);

	/**
	 * Find an event by its stable identifier, including removed events.
	 * @param id the event identifier
	 * @return the event, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple events match
	 */
	Event getEventById(String id);

	/**
	 * Create or update an event, assigning a stable identifier if needed and recording changes in its audit trail.
	 * @param event the event to persist
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void saveEvent(Event event, DatabaseActionContext context, String rationale);

	/**
	 * Mark an event as removed without deleting its row.
	 * @param event the event to remove
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void removeEvent(Event event, DatabaseActionContext context, String rationale);

	/**
	 * Clear an event's removal flag and record the restoration in its audit trail.
	 * @param event the event to restore
	 * @param context the database action context
	 * @param rationale the reason recorded in the audit trail
	 */
	void restoreEvent(Event event, DatabaseActionContext context, String rationale);

	/**
	 * Find non-removed events belonging to a scope.
	 * @param scopePk the scope primary key
	 * @return the matching events, or an empty list
	 */
	List<Event> getEventsByScopePk(Long scopePk);

	/**
	 * Find non-removed events of a configured model in a scope.
	 * @param scopePk the scope primary key
	 * @param eventModelId the event model identifier
	 * @return the matching events, or an empty list
	 */
	List<Event> getEventsByScopePkAndEventModelId(Long scopePk, String eventModelId);

	/**
	 * Find events of a configured model, including removed events.
	 * @param eventModelId the event model identifier
	 * @return the matching events, or an empty list
	 */
	List<Event> getAllEventsByEventModelId(String eventModelId);

	/**
	 * Find events belonging to a scope, including removed events.
	 * @param scopePk the scope primary key
	 * @return the matching events, or an empty list
	 */
	List<Event> getAllEventsByScopePk(Long scopePk);

	/**
	 * Find events of a configured model in a scope, including removed events.
	 * @param scopePk the scope primary key
	 * @param eventModelId the event model identifier
	 * @return the matching events, or an empty list
	 */
	List<Event> getAllEventsByScopePkAndEventModelId(Long scopePk, String eventModelId);

	/**
	 * Find a non-removed event by scope, model and event group number.
	 * @param scopePk the scope primary key
	 * @param eventModelId the event model identifier
	 * @param eventNumber the event group number
	 * @return the event, or {@code null} if absent
	 * @throws ch.rodano.core.services.dao.exception.NotUniqueResultException if multiple events match
	 */
	Event getEventByScopePkAndEventModelIdAndEventNumber(Long scopePk, String eventModelId, int eventNumber);

	/**
	 * Read event audit snapshots in chronological order.
	 * @param event the audited event
	 * @param timeframe optional exclusive date bounds
	 * @param actorPk optional primary key matching either the audit user or robot
	 * @return the ordered snapshots, or an empty set
	 */
	NavigableSet<EventAuditTrail> getAuditTrails(Event event, Optional<Timeframe> timeframe, Optional<Long> actorPk);

	/**
	 * Read snapshots where a property's value differs from the preceding snapshot within the requested timeframe.
	 * @param event the audited event
	 * @param timeframe optional exclusive date bounds
	 * @param property the property value extractor
	 * @return the ordered change snapshots, including the first snapshot
	 */
	NavigableSet<EventAuditTrail> getAuditTrailsForProperty(Event event, Optional<Timeframe> timeframe, Function<EventAuditTrail, Object> property);

	/**
	 * Read snapshots where the selected property values differ from the preceding snapshot within the timeframe.
	 * @param event the audited event
	 * @param timeframe optional exclusive date bounds
	 * @param properties the property value extractors
	 * @return the ordered change snapshots; an empty set when no properties are selected
	 */
	NavigableSet<EventAuditTrail> getAuditTrailsForProperties(Event event, Optional<Timeframe> timeframe, List<Function<EventAuditTrail, Object>> properties);
}
