package ch.rodano.core.services.dao.mail;

import java.util.Collection;
import java.util.List;

import ch.rodano.api.dto.paging.PagedResult;
import ch.rodano.core.model.audit.DatabaseActionContext;
import ch.rodano.core.model.mail.Mail;
import ch.rodano.core.model.mail.MailAttachment;
import ch.rodano.core.model.mail.MailSearch;
import ch.rodano.core.model.mail.MailStatus;

public interface MailDAOService {
	/**
	 * Find a mail by primary key.
	 * @param pk the mail primary key
	 * @return the mail, or {@code null} if absent
	 */
	Mail getMailByPk(Long pk);

	/**
	 * Find mails by primary keys without placeholders for missing keys.
	 * @param pks the primary keys; an empty collection yields an empty list
	 * @return the matching mails
	 */
	List<Mail> getMailsByPks(Collection<Long> pks);

	/**
	 * Find mails of a status in ascending primary-key order.
	 * @param status the required status
	 * @param limit the maximum number of mails to retrieve
	 * @return the matching mails, or an empty list
	 */
	List<Mail> getMailsByStatus(MailStatus status, Integer limit);

	/**
	 * Create or update mail metadata without changing attachments.
	 * @param mail the mail to persist
	 * @param context the database action context
	 * @param rationale the persistence rationale
	 * @return the persisted mail
	 */
	Mail saveMail(Mail mail, DatabaseActionContext context, String rationale);

	/**
	 * Create or update a mail and the supplied attachments, assigning each attachment to that mail.
	 * Existing attachments omitted from the list are retained.
	 * @param mail the mail to persist
	 * @param mailAttachments the attachments to create or update
	 * @param context the database action context
	 * @param rationale the persistence rationale
	 * @return the persisted mail
	 */
	Mail saveMail(Mail mail, List<MailAttachment> mailAttachments, DatabaseActionContext context, String rationale);

	/**
	 * Search mails using the supplied filters, ordering and pagination; creation-date bounds are inclusive.
	 * @param search the mail search criteria
	 * @return a page of matching mails with pagination metadata
	 */
	PagedResult<Mail> search(MailSearch search);
}
