import {describe, it, expect, vi} from 'vitest';
import {TestBed} from '@angular/core/testing';
import {MAT_DIALOG_DATA, MatDialogRef} from '@angular/material/dialog';
import {WorkflowAction} from '@core/model/workflow-action';
import {WorkflowSignatureComponent} from './workflow-signature.component';

//Requirement identifiers in test names are retained in the release JUnit report.
describe('WorkflowSignatureComponent', () => {
	it('[ELECTRONIC_SIGNATURE] displays the configured statement before credentials and confirmation', async () => {
		const action: WorkflowAction = {
			id: 'SIGN',
			workflowId: 'REVIEW',
			shortname: {en: 'Sign'},
			longname: {},
			description: {},
			requireSignature: true,
			requireSignatureText: {en: 'I certify that <strong>these data are complete</strong>.'},
			documentable: false,
			documentableOptions: [],
			icon: ''
		};
		await TestBed.configureTestingModule({
			imports: [WorkflowSignatureComponent],
			providers: [
				{provide: MAT_DIALOG_DATA, useValue: {action, workflowableName: 'Review'}},
				{provide: MatDialogRef, useValue: {close: vi.fn()}}
			]
		}).compileComponents();
		const fixture = TestBed.createComponent(WorkflowSignatureComponent);
		fixture.detectChanges();

		const element: HTMLElement = fixture.nativeElement;
		const statement = element.querySelector('mat-dialog-content p');
		expect(statement?.textContent).toBe('I certify that these data are complete.');
		expect(statement?.querySelector('strong')?.textContent).toBe('these data are complete');
		expect(fixture.componentInstance.passwordForm.getRawValue()).toEqual({email: '', password: ''});
		const sign = element.querySelector<HTMLButtonElement>('button[type="submit"]');
		expect(sign?.disabled).toBe(true);

		fixture.componentInstance.passwordForm.setValue({email: 'signer@example.org', password: 'secret'});
		fixture.detectChanges();
		expect(sign?.disabled).toBe(false);
		expect(statement?.textContent).toBe('I certify that these data are complete.');
	});
});
