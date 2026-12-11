package bo.edu.unitepc.sisa;

import bo.edu.unitepc.sisa.api.controller.CatalogoAcademicoController;
import bo.edu.unitepc.sisa.api.dto.gateway.GroupItemDto;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.model.SeaCarrera;
import bo.edu.unitepc.sisa.domain.model.SeaGrupo;
import bo.edu.unitepc.sisa.domain.model.SeaMateria;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.GrupoDocenteCatalogItem;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.ReportScope;
import bo.edu.unitepc.sisa.service.SeaDocenteAutoProvisionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScuCatalogDeduplicationTest {

    @Mock private UnitepcGatewayClient gatewayClient;
    @Mock private SedeRepository sedeRepository;
    @Mock private CarreraRepository carreraRepository;
    @Mock private AsignaturaRepository asignaturaRepository;
    @Mock private SeaCarreraRepository seaCarreraRepository;
    @Mock private SeaMateriaRepository seaMateriaRepository;
    @Mock private SeaGrupoRepository seaGrupoRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private SeaSedeRepository seaSedeRepository;
    @Mock private SeaDocenteAutoProvisionService autoProvisionService;
    @Mock private SeaSyncAuditLogRepository syncAuditLogRepository;

    @Test
    void avoidsCrossCareerCodeLeakAndPrefersCanonicalSeaCodeOverMatPrefix() {
        ScuGrupoCatalogService service = new ScuGrupoCatalogService(
                gatewayClient, sedeRepository, carreraRepository, asignaturaRepository,
                seaCarreraRepository, seaMateriaRepository, seaGrupoRepository, usuarioRepository
        );

        String cbaUuid = ScuGrupoCatalogService.BRANCH_UUID_BY_SEDE_CODE.get("CBA");
        SeaCarrera scEle = new SeaCarrera("car-ele", "CARELE", "Ing. Electrónica", "CBA");
        SeaCarrera scSis = new SeaCarrera("car-sis", "CARSIS", "Ing. de Sistemas", "CBA");
        when(seaCarreraRepository.findAll()).thenReturn(List.of(scEle, scSis));

        // Legacy MAT-* cached row vs canonical SIS-113 row
        SeaMateria matLegacy = new SeaMateria("m-leg", "MAT-ABC1234567", "PROGRAMACION I", (short) 1, "syl-113", "car-sis");
        SeaMateria matReal = new SeaMateria("m-real", "SIS-113", "PROGRAMACIÓN I", (short) 1, "syl-113", "car-sis");
        SeaMateria matEle = new SeaMateria("m-ele", "ELC-113", "PROGRAMACIÓN I", (short) 1, "syl-elc-113", "car-ele");
        when(seaMateriaRepository.findAll()).thenReturn(List.of(matLegacy, matReal, matEle));

        GroupItemDto gTa = new GroupItemDto(
                "g-ta", "TA-01", "TA", "Ing. Juan Perez", "1112223",
                "Aula 101", "LU 08:00-10:00", "JPII", "PROGRAMACIÓN I", "CARSIS",
                "syl-113", 30, Collections.emptyList(), null, true, "car-sis", cbaUuid
        );
        GroupItemDto gPa = new GroupItemDto(
                "g-pa", "PA-01", "PR", "Ing. Juan Perez", "1112223",
                "Lab 1", "MI 08:00-10:00", "JPII", "PROGRAMACION I", "CARSIS",
                "syl-113", 30, Collections.emptyList(), null, false, "car-sis", cbaUuid
        );
        when(gatewayClient.getGroups("2-2026", cbaUuid, null, null)).thenReturn(List.of(gTa, gPa));
        when(gatewayClient.resolveBranchOfficeCodeById(cbaUuid)).thenReturn("CBA");

        ReportScope scope = new ReportScope(
                RolUsuario.ROLE_DIR_CARRERA, "CARRERA", true, true,
                1L, "CBA", "Cochabamba", Set.of("CARSIS", "SIS"), Set.of("CARSIS", "SIS"), "CARSIS", "CARSIS"
        );

        List<GrupoDocenteCatalogItem> items = service.loadGroupsForScope(scope, "CARSIS", "2-2026");
        assertEquals(2, items.size());
        assertTrue(items.stream().allMatch(i -> "SIS-113".equals(i.materiaCodigo())));

        Map<String, String> legacyAliases = ScuGrupoCatalogService.buildLegacyCodeAliasMap(items);
        assertEquals("SIS-113", legacyAliases.get("MAT-SYL-113"));
    }

    @Test
    void localFallbackGroupsIncludeEnrichedCourseNameAndDeduplicateRemoteIds() {
        CatalogoAcademicoController controller = new CatalogoAcademicoController(
                gatewayClient, seaSedeRepository, seaCarreraRepository, seaMateriaRepository,
                seaGrupoRepository, autoProvisionService, syncAuditLogRepository
        );

        GroupItemDto g1 = new GroupItemDto("grp-1", "TA-01", "TA", "Docente A", "123", "A1", "LU 08:00", "JPII", 20);
        GroupItemDto g1Dup = new GroupItemDto("grp-1", "TA-01", "TA", "Docente A", "123", "A1", "LU 08:00", "JPII", 20);
        when(gatewayClient.getGroups("2-2026", "cba", "car-sis", null)).thenReturn(List.of(g1, g1Dup));

        ResponseEntity<List<GroupItemDto>> remoteResp = controller.getGroups("2-2026", "cba", "car-sis", null, null);
        assertNotNull(remoteResp.getBody());
        assertEquals(1, remoteResp.getBody().size());

        when(gatewayClient.getGroups(any(), any(), any(), any())).thenThrow(new RuntimeException("offline"));
        SeaCarrera scSis = new SeaCarrera("car-sis", "CARSIS", "Sistemas", "CBA");
        SeaMateria mat = new SeaMateria("m-113", "SIS-113", "PROGRAMACIÓN I", (short) 1, "syl-113", "car-sis");
        SeaGrupo sg = new SeaGrupo("g-local", "TA-01", "TA", "Docente A", "123", "LU 08:00", "A1", "JPII", "m-113");
        when(seaCarreraRepository.findAll()).thenReturn(List.of(scSis));
        when(seaMateriaRepository.findAll()).thenReturn(List.of(mat));
        when(seaGrupoRepository.findAll()).thenReturn(List.of(sg));

        ResponseEntity<List<GroupItemDto>> fallbackResp = controller.getGroups("2-2026", "cba", "car-sis", null, null);
        assertNotNull(fallbackResp.getBody());
        assertEquals(1, fallbackResp.getBody().size());
        assertEquals("PROGRAMACIÓN I", fallbackResp.getBody().get(0).courseName());
        assertEquals("CARSIS", fallbackResp.getBody().get(0).careerCode());
    }
}
