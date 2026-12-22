import {Service, inject} from '@angular/core';
import {HttpClient, HttpContext, HttpParams} from '@angular/common/http';
import {HttpParamsService} from './http-params.service';
import {APIService} from './api.service';
import {Observable} from 'rxjs';
import {Mail} from '../model/mail';
import {MailSearch} from '../utilities/search/mail-search';
import {PagedResultMail} from '../model/paged-result-mail';
import {reviveDates} from '../decorators/revive-dates.decorator';
import {MailCreation} from '../model/mail-creation';
import {SmtpConfiguration} from '../model/smtp-configuration';
import {REQUEST_TIMEOUT} from '../../interceptors/auth.interceptor';

//the backend sends the e-mail synchronously, so this must remain higher than the cumulated SMTP timeouts of the backend
//sending can wait up to 10 seconds on each step (connection, read and write), so 3 * 10 seconds, plus a margin for the rest of the request
const SEND_TIMEOUT_MS = 35_000;

@Service()
export class MailsService {
	private serviceUrl: string;

	private readonly http = inject(HttpClient);
	private readonly httpParamsService = inject(HttpParamsService);
	private readonly apiService = inject(APIService);

	constructor() {
		this.serviceUrl = `${this.apiService.getApiUrl()}/mails`;
	}

	@reviveDates
	get(mailPk: number): Observable<Mail> {
		return this.http.get<Mail>(`${this.serviceUrl}/${mailPk}`);
	}

	@reviveDates
	search(search: MailSearch): Observable<PagedResultMail> {
		const params = this.httpParamsService.toHttpParams(search);
		return this.http.get<PagedResultMail>(this.serviceUrl, {params});
	}

	getExportUrl(search: MailSearch): string {
		const params = this.httpParamsService.toHttpParams(search, ['pageSize', 'pageIndex', 'sortBy', 'orderAscending']);
		return `${this.serviceUrl}/export?${params}`;
	}

	send(mail: MailCreation): Observable<Mail> {
		const context = new HttpContext().set(REQUEST_TIMEOUT, SEND_TIMEOUT_MS);
		return this.http.post<Mail>(this.serviceUrl, mail, {context});
	}

	getAttachmentByPk(mailPk: number, attPk: number): string {
		return `${this.serviceUrl}/${mailPk}/attachments/${attPk}`;
	}

	getSmtpConfiguration(): Observable<SmtpConfiguration> {
		return this.http.get<SmtpConfiguration>(`${this.serviceUrl}/smtp-configuration`);
	}

	getOrigins(): Observable<string[]> {
		return this.http.get<string[]>(`${this.serviceUrl}/origins`);
	}

	getStatuses(): Observable<string[]> {
		return this.http.get<string[]>(`${this.serviceUrl}/statuses`);
	}

	resendMails(mails: Mail[]): Observable<string> {
		let params = new HttpParams();
		mails.map(mail => mail.pk).forEach(mailPk => {
			params = params.append('mailPks', mailPk);
		});

		return this.http.post<string>(`${this.serviceUrl}/resend`, null, {params});
	}
}
