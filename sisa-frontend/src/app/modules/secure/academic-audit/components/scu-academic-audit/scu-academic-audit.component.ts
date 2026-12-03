import { Component, OnInit, OnDestroy } from '@angular/core';
import { ScuAuditoriaInSituModel } from '@shared/models/scu-audit.model';
import { ScuAuditStatusEnum } from '@shared/enums/scu-audit-status.enum';

/**
 * Academic Audit Workspace Component (Frame 3).
 *
 * @author GentleAI SISA Architecture Team
 */
@Component({
  selector: 'scu-academic-audit',
  templateUrl: './scu-academic-audit.component.html',
  styleUrls: ['./scu-academic-audit.component.scss']
})
export class ScuAcademicAuditComponent implements OnInit, OnDestroy {

  public matchedClassData: any = null;
  public recentAudits: ScuAuditoriaInSituModel[] = [];

  public ngOnInit(): void {
    this._initialize();
  }

  public ngOnDestroy(): void {
    this._finalize();
  }

  public onClassMatched(data: any): void {
    this.matchedClassData = data;
  }

  public onAuditFinalized(audit: ScuAuditoriaInSituModel): void {
    this.recentAudits.unshift(audit);
  }

  private _initialize(): void {
    this._loadRecentAudits();
  }

  private _finalize(): void {
    // Cleanup
  }

  private _loadRecentAudits(): void {
    this.recentAudits = [];
  }
}
