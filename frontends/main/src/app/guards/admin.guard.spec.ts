import {TestBed} from '@angular/core/testing';
import {ActivatedRouteSnapshot, provideRouter, Router, RouterStateSnapshot} from '@angular/router';
import {firstValueFrom, isObservable, of, throwError} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {MeService} from '@core/services/me.service';
import {AuthStateService} from '../services/auth-state.service';
import {adminGuard} from './admin.guard';

describe('adminGuard', () => {
	const hasToken = vi.fn();
	const tryToGet = vi.fn();

	beforeEach(() => {
		hasToken.mockReturnValue(true);
		tryToGet.mockReset();
		TestBed.configureTestingModule({
			providers: [
				provideRouter([]),
				{provide: AuthStateService, useValue: {hasToken}},
				{provide: MeService, useValue: {tryToGet}}
			]
		});
	});

	async function check(url = '/administration/management') {
		const result = TestBed.runInInjectionContext(() => adminGuard({} as ActivatedRouteSnapshot, {url} as RouterStateSnapshot));
		return isObservable(result) ? firstValueFrom(result) : result;
	}

	it('allows administrators', async () => {
		tryToGet.mockReturnValue(of({admin: true}));
		expect(await check()).toBe(true);
	});

	it.each([false, undefined])('redirects non-administrators (%s) to access denied', async admin => {
		tryToGet.mockReturnValue(of({admin}));
		const result = await check();
		expect(TestBed.inject(Router).serializeUrl(result as never)).toBe('/error;context=forbidden');
	});

	it('redirects anonymous visitors to login without fetching the user', async () => {
		hasToken.mockReturnValue(false);
		const result = await check('/send-test-mail');
		expect(TestBed.inject(Router).serializeUrl(result as never)).toBe('/login?returnUrl=%2Fsend-test-mail');
		expect(tryToGet).not.toHaveBeenCalled();
	});

	it('redirects expired sessions to login', async () => {
		tryToGet.mockReturnValue(of(undefined));
		const result = await check('/robots');
		expect(TestBed.inject(Router).serializeUrl(result as never)).toBe('/login?returnUrl=%2Frobots');
	});

	it('denies access when user verification fails', async () => {
		tryToGet.mockReturnValue(throwError(() => new Error('Unavailable')));
		const result = await check();
		expect(TestBed.inject(Router).serializeUrl(result as never)).toBe('/error;context=forbidden');
	});
});
