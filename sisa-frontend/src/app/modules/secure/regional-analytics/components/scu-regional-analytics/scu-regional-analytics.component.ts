import { Component, OnInit, OnDestroy } from '@angular/core';
import { Subject } from 'rxjs';
import { takeUntil } from 'rxjs/operators';
import { ScuRegionalHttpService } from '../../http/scu-regional.http';
import { ScuReincidenciaModel } from '@shared/models/scu-audit.model';

/**
 * Regional Analytics & Disciplinary Governance Workspace Component (Frame 4).
 *
 * @author GentleAI SISA Architecture Team
 */
@Component({
  selector: 'scu-regional-analytics',
  templateUrl: './scu-regional-analytics.component.html',
  styleUrls: ['./scu-regional-analytics.component.scss']
})
export class ScuRegionalAnalyticsComponent implements OnInit, OnDestroy {

  public recurrences: ScuReincidenciaModel[] = [];
  public isLoading: boolean = false;

  private readonly _destroy$ = new Subject<void>();

  constructor(private readonly _regionalHttp: ScuRegionalHttpService) {}

  public ngOnInit(): void {
    this._initialize();
  }

  public ngOnDestroy(): void {
    this._finalize();
  }

  public onRecurrenceResolved(id: number | undefined): void {
    if (id) {
      const target = this.recurrences.find(r => r.id === id);
      if (target) {
        target.estado = 'SUBSANADO';
      }
    }
  }

  private _initialize(): void {
    this._loadRecurrences();
  }

  private _finalize(): void {
    this._destroy$.next();
    this._destroy$.complete();
  }

  private _loadRecurrences(): void {
    this.isLoading = true;
    this._regionalHttp.getRecurrences(1)
      .pipe(takeUntil(this._destroy$))
      .subscribe({
        next: (res) => {
          this.recurrences = res.data || [];
          this.isLoading = false;
        },
        error: () => {
          this.recurrences = [];
          this.isLoading = false;
        }
      });
  }
}
