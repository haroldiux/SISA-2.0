import { Injectable } from '@angular/core';
import { BehaviorSubject, Observable } from 'rxjs';
import { ScuRoleEnum } from '@shared/enums/scu-role.enum';
import { ScuAuthResponseModel, ScuUserModel } from '@shared/models/scu-user.model';

/**
 * Authentication and Persona session manager service.
 *
 * @author GentleAI SISA Architecture Team
 */
@Injectable({
  providedIn: 'root'
})
export class ScuAuthService {

  public readonly currentUser$: Observable<ScuUserModel | null>;

  private readonly _currentUserSubject: BehaviorSubject<ScuUserModel | null>;
  private readonly _TOKEN_KEY = 'scu_access_token';
  private readonly _REFRESH_KEY = 'scu_refresh_token';
  private readonly _USER_KEY = 'scu_user_info';

  constructor() {
    const savedUser = localStorage.getItem(this._USER_KEY);
    const initialUser: ScuUserModel | null = savedUser ? JSON.parse(savedUser) : null;
    this._currentUserSubject = new BehaviorSubject<ScuUserModel | null>(initialUser);
    this.currentUser$ = this._currentUserSubject.asObservable();
  }

  public get currentUserValue(): ScuUserModel | null {
    return this._currentUserSubject.value;
  }

  public get currentRole(): ScuRoleEnum | null {
    return this._currentUserSubject.value ? this._currentUserSubject.value.role : null;
  }

  public getAccessToken(): string | null {
    return localStorage.getItem(this._TOKEN_KEY);
  }

  public setSession(authData: ScuAuthResponseModel): void {
    localStorage.setItem(this._TOKEN_KEY, authData.accessToken || authData.token || '');
    if (authData.refreshToken) {
      localStorage.setItem(this._REFRESH_KEY, authData.refreshToken);
    } else {
      localStorage.removeItem(this._REFRESH_KEY);
    }
    localStorage.setItem(this._USER_KEY, JSON.stringify(authData.user));
    this._currentUserSubject.next(authData.user);
  }

  public switchRolePersona(role: ScuRoleEnum): void {
    const current = this._currentUserSubject.value;
    if (!current) return;
    const updated: ScuUserModel = { ...current, role };
    localStorage.setItem(this._USER_KEY, JSON.stringify(updated));
    this._currentUserSubject.next(updated);
  }

  public logout(): void {
    localStorage.removeItem(this._TOKEN_KEY);
    localStorage.removeItem(this._REFRESH_KEY);
    localStorage.removeItem(this._USER_KEY);
    this._currentUserSubject.next(null);
  }

  public isAuthenticated(): boolean {
    return this._currentUserSubject.value !== null && !!this.getAccessToken();
  }

  public hasRole(role: ScuRoleEnum): boolean {
    return this._currentUserSubject.value?.role === role;
  }
}
