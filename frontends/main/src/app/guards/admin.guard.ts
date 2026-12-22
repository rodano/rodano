import {inject} from '@angular/core';
import {CanActivateFn, Router} from '@angular/router';
import {catchError, map, of} from 'rxjs';
import {MeService} from '@core/services/me.service';
import {AuthStateService} from '../services/auth-state.service';
import {ErrorContext} from '../error/error-context';

export const adminGuard: CanActivateFn = (_, state) => {
	const authStateService = inject(AuthStateService);
	const meService = inject(MeService);
	const router = inject(Router);
	const login = router.createUrlTree(['/login'], {queryParams: {returnUrl: state.url}});
	const forbidden = router.createUrlTree(['/error', {context: ErrorContext.FORBIDDEN}]);
	if(!authStateService.hasToken()) {
		return login;
	}
	return meService.tryToGet().pipe(
		map(user => user ? user.admin === true ? true : forbidden : login),
		catchError(() => of(forbidden))
	);
};
