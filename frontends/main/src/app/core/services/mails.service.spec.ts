import {TestBed} from '@angular/core/testing';
import {provideHttpClient} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {afterEach, beforeEach, describe, expect, it} from 'vitest';
import {APIService} from './api.service';
import {MailsService} from './mails.service';
import {SKIP_ERROR_HANDLING} from '../../interceptors/auth.interceptor';

describe('MailsService SMTP configuration', () => {
	let service: MailsService;
	let http: HttpTestingController;

	beforeEach(() => {
		TestBed.configureTestingModule({
			providers: [
				provideHttpClient(),
				provideHttpClientTesting(),
				{provide: APIService, useValue: {getApiUrl: () => '/api'}}
			]
		});
		service = TestBed.inject(MailsService);
		http = TestBed.inject(HttpTestingController);
	});

	afterEach(() => http.verify());

	it('fetches the dedicated endpoint with standard error handling', () => {
		const configuration = {host: 'localhost', port: 25, username: '', authenticationEnabled: false, startTlsEnabled: true};
		service.getSmtpConfiguration().subscribe(result => expect(result).toEqual(configuration));
		const request = http.expectOne('/api/mails/smtp-configuration');
		expect(request.request.method).toBe('GET');
		expect(request.request.context.get(SKIP_ERROR_HANDLING)).toBe(false);
		request.flush(configuration);
	});
});
