import {Component, DestroyRef, OnInit, signal} from '@angular/core';
import {HttpErrorResponse} from '@angular/common/http';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {finalize} from 'rxjs/operators';
import {Validators, ReactiveFormsModule, FormGroup, FormControl} from '@angular/forms';
import {MatButton} from '@angular/material/button';
import {MatInput} from '@angular/material/input';
import {MatFormField, MatLabel} from '@angular/material/form-field';
import {MailsService} from '@core/services/mails.service';
import {NotificationService} from '../services/notification.service';
import {MailCreation} from '@core/model/mail-creation';
import {MeService} from '@core/services/me.service';
import {MailStatus} from '@core/model/mail-status';
import {SmtpConfiguration} from '@core/model/smtp-configuration';

@Component({
	templateUrl: './send-test-mail.component.html',
	styleUrls: ['./send-test-mail.component.css'],
	imports: [
		ReactiveFormsModule,
		MatLabel,
		MatFormField,
		MatInput,
		MatButton
	]
})
export class SendTestMailComponent implements OnInit {
	readonly error = signal<string | undefined>(undefined);
	readonly loading = signal(false);
	readonly smtpConfiguration = signal<SmtpConfiguration | undefined>(undefined);
	mailForm = new FormGroup({
		recipient: new FormControl('', [Validators.required]),
		subject: new FormControl('Test email', [Validators.required]),
		body: new FormControl('This is a test email. If you received this, it\'s working!', [Validators.required])
	});

	constructor(
		private meService: MeService,
		private mailService: MailsService,
		private notificationService: NotificationService,
		private destroyRef: DestroyRef
	) { }

	ngOnInit() {
		this.meService.get().pipe(takeUntilDestroyed(this.destroyRef)).subscribe(user => this.mailForm.controls.recipient.setValue(user.email));
		this.mailService.getSmtpConfiguration().pipe(
			takeUntilDestroyed(this.destroyRef)
		).subscribe(configuration => this.smtpConfiguration.set(configuration));
	}

	sendMail() {
		this.error.set(undefined);
		this.loading.set(true);
		const mail = this.mailForm.value as MailCreation;
		this.mailService.send(mail).pipe(
			takeUntilDestroyed(this.destroyRef),
			finalize(() => this.loading.set(false))
		).subscribe({
			next: mail => {
				if(mail.status === MailStatus.FAILED) {
					this.error.set(`Unable to send email: ${mail.error}`);
				}
				else {
					this.notificationService.showSuccess('Email sent');
				}
			},
			//timeouts and network errors do not contain a response body
			error: response => {
				const message = response instanceof HttpErrorResponse && response.error?.message ? response.error.message : 'No response from the server';
				this.error.set(`Unable to send email: ${message}`);
			}
		});
	}
}
