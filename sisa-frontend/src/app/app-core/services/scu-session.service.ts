import { Injectable } from '@angular/core';
import { BehaviorSubject, Observable } from 'rxjs';
import { ScuAsignacionDocenteModel, ScuGestionModel } from '@shared/models/scu-academic.model';

/**
 * Global Academic session and current assignment context service.
 *
 * @author GentleAI SISA Architecture Team
 */
@Injectable({
  providedIn: 'root'
})
export class ScuSessionService {

  public readonly activeGestion$: Observable<ScuGestionModel | null>;
  public readonly selectedAssignment$: Observable<ScuAsignacionDocenteModel | null>;

  private readonly _activeGestionSubject: BehaviorSubject<ScuGestionModel | null>;
  private readonly _selectedAssignmentSubject: BehaviorSubject<ScuAsignacionDocenteModel | null>;

  constructor() {
    this._activeGestionSubject = new BehaviorSubject<ScuGestionModel | null>(null);
    this._selectedAssignmentSubject = new BehaviorSubject<ScuAsignacionDocenteModel | null>(null);

    this.activeGestion$ = this._activeGestionSubject.asObservable();
    this.selectedAssignment$ = this._selectedAssignmentSubject.asObservable();
  }

  public setActiveGestion(gestion: ScuGestionModel): void {
    this._activeGestionSubject.next(gestion);
  }

  public setSelectedAssignment(assignment: ScuAsignacionDocenteModel): void {
    this._selectedAssignmentSubject.next(assignment);
  }

  public get selectedAssignmentValue(): ScuAsignacionDocenteModel | null {
    return this._selectedAssignmentSubject.value;
  }

  public getActiveSedeId(): number | null {
    return this._selectedAssignmentSubject.value?.sedeId ?? null;
  }
}
