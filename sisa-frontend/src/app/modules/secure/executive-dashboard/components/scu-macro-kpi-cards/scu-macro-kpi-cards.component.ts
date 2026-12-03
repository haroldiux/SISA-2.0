import { Component, OnInit, OnDestroy } from '@angular/core';

/**
 * Institutional Macro KPI summary cards component.
 *
 * @author GentleAI SISA Architecture Team
 */
@Component({
  selector: 'scu-macro-kpi-cards',
  templateUrl: './scu-macro-kpi-cards.component.html',
  styleUrls: ['./scu-macro-kpi-cards.component.scss']
})
export class ScuMacroKpiCardsComponent implements OnInit, OnDestroy {

  public totalDocentesNacional = 0;
  public materiasMapeadas = 0;
  public cumplimientoPacGlobal = 0;
  public auditoriasEjecutadas = 0;
  public tasaConformidadAudit = 0;

  public ngOnInit(): void {
    this._initialize();
  }

  public ngOnDestroy(): void {
    this._finalize();
  }

  private _initialize(): void {
    // KPI init
  }

  private _finalize(): void {
    // Cleanup
  }
}
