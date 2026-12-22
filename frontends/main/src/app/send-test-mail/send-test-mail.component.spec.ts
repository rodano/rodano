import {ComponentFixture, TestBed} from '@angular/core/testing';
import {of, Subject} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {MailsService} from '@core/services/mails.service';
import {MeService} from '@core/services/me.service';
import {MailStatus} from '@core/model/mail-status';
import {SmtpConfiguration} from '@core/model/smtp-configuration';
import {NotificationService} from '../services/notification.service';
import {SendTestMailComponent} from './send-test-mail.component';

describe('SendTestMailComponent SMTP configuration', () => {
	let fixture: ComponentFixture<SendTestMailComponent>;
	const configuration: SmtpConfiguration = {
		host: 'smtp.example.org', port: 587, username: 'mailer', authenticationEnabled: true, startTlsEnabled: true,
		senderEmail: 'sender@example.org'
	};
	const getSmtpConfiguration = vi.fn();
	const send = vi.fn();
	const showSuccess = vi.fn();

	beforeEach(async () => {
		getSmtpConfiguration.mockReturnValue(of(configuration));
		send.mockReset();
		showSuccess.mockClear();
		await TestBed.configureTestingModule({
			imports: [SendTestMailComponent],
			providers: [
				{provide: MeService, useValue: {get: () => of({email: 'admin@example.org'})}},
				{provide: MailsService, useValue: {getSmtpConfiguration, send}},
				{provide: NotificationService, useValue: {showSuccess}}
			]
		}).compileComponents();
	});

	function render() {
		fixture = TestBed.createComponent(SendTestMailComponent);
		fixture.detectChanges();
		return fixture.nativeElement as HTMLElement;
	}

	it('displays the non-secret SMTP settings above the form', () => {
		const element = render();
		const settings = element.querySelector('dl')!;
		const form = element.querySelector('form')!;
		expect(Array.from(settings.querySelectorAll('dd'), value => value.textContent?.trim())).toEqual([
			'smtp.example.org', '587', 'mailer', 'Enabled', 'Enabled', 'sender@example.org'
		]);
		expect(settings.compareDocumentPosition(form) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
		expect(settings.textContent).not.toContain('Password');
		expect(fixture.componentInstance.mailForm.controls.recipient.value).toBe('admin@example.org');
	});

	it('shows unauthenticated relay settings clearly', () => {
		getSmtpConfiguration.mockReturnValue(of({...configuration, username: '', authenticationEnabled: false, startTlsEnabled: false}));
		const element = render();
		expect(element.querySelector('dl')?.textContent).toContain('Not configured');
		expect(element.querySelectorAll('dd')[3].textContent).toBe('Disabled');
		expect(element.querySelectorAll('dd')[4].textContent).toBe('Disabled');
	});

	it('displays configuration when it arrives without a loading message', () => {
		const response = new Subject<SmtpConfiguration>();
		getSmtpConfiguration.mockReturnValue(response);
		const element = render();
		expect(element.querySelector('dl')).toBeNull();
		expect(element.querySelector('[role="status"]')).toBeNull();
		response.next(configuration);
		response.complete();
		fixture.detectChanges();
		expect(element.querySelector('dl')).not.toBeNull();
	});

	it('keeps sending usable while configuration is pending', () => {
		getSmtpConfiguration.mockReturnValue(new Subject<SmtpConfiguration>());
		send.mockReturnValue(of({status: MailStatus.SENT}));
		const element = render();
		expect(element.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false);
		fixture.componentInstance.sendMail();
		expect(send).toHaveBeenCalledWith({
			recipient: 'admin@example.org', subject: 'Test email', body: 'This is a test email. If you received this, it\'s working!'
		});
		expect(showSuccess).toHaveBeenCalledWith('Email sent');
	});
});
