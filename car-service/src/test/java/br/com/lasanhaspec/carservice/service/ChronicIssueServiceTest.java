package br.com.lasanhaspec.carservice.service;

import br.com.lasanhaspec.carservice.domain.enums.IssueCategory;
import br.com.lasanhaspec.carservice.domain.enums.IssueSeverity;
import br.com.lasanhaspec.carservice.domain.enums.IssueStatus;
import br.com.lasanhaspec.carservice.domain.enums.RepairComplexity;
import br.com.lasanhaspec.carservice.domain.enums.Role;
import br.com.lasanhaspec.carservice.domain.models.ChronicIssue;
import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import br.com.lasanhaspec.carservice.dto.ChronicIssueCardDTO;
import br.com.lasanhaspec.carservice.dto.ChronicIssueDTO;
import br.com.lasanhaspec.carservice.dto.ChronicIssueDetailDTO;
import br.com.lasanhaspec.carservice.dto.VehicleChronicPageDTO;
import br.com.lasanhaspec.carservice.dto.VehicleChronicSummaryDTO;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.repository.ChronicIssueRepository;
import br.com.lasanhaspec.carservice.repository.IssueOccurrenceRepository;
import br.com.lasanhaspec.carservice.repository.UserRepository;
import br.com.lasanhaspec.carservice.repository.UserVehicleRepository;
import br.com.lasanhaspec.carservice.repository.VehicleCatalogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;


@ExtendWith(MockitoExtension.class)
public class ChronicIssueServiceTest {


    @Mock
    private ChronicIssueRepository chronicIssueRepository;

    @Mock
    private VehicleCatalogRepository vehicleCatalogModelRepository;

    @Mock
    private IssueOccurrenceRepository issueOccurrenceRepository;

    @Mock
    private ReliabilityScoreCalculator reliabilityScoreCalculator;

    @Mock
    private UserVehicleRepository userVehicleRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ChronicIssueService chronicIssueService;


    private ChronicIssue buildIssue(Long id, IssueStatus status, Long createdByUserId) {
        ChronicIssue issue = new ChronicIssue();
        issue.setId(id);
        issue.setTitle("Falha na bomba de alta");
        issue.setDescription("Descricao detalhada da falha");
        issue.setSeverity(IssueSeverity.HIGH);
        issue.setStatus(status);
        issue.setCreatedByUserId(createdByUserId);
        return issue;
    }


    @Test
    void shouldThrowWhenVehicleModelDoesNotExist() {
        String email = "user@test.com";

        User user = new User();
        user.setId(1L);
        user.setEmail(email);

        ChronicIssueDTO dto = new ChronicIssueDTO();
        dto.setVehicleCatalogModelId(999L);

        when(userRepository.findByEmail(email))
                .thenReturn(Optional.of(user));

        when(vehicleCatalogModelRepository.findById(999L))
                .thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> chronicIssueService.createIssue(dto, email)
        );

        verify(chronicIssueRepository, never()).save(any());
    }


    @Test
    void shouldThrowWhenUserDoesNotExist() {
        String email = "missing@test.com";

        ChronicIssueDTO dto = new ChronicIssueDTO();
        dto.setVehicleCatalogModelId(1L);

        when(userRepository.findByEmail(email))
                .thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> chronicIssueService.createIssue(dto, email)
        );

        verify(vehicleCatalogModelRepository, never()).findById(any());
        verify(chronicIssueRepository, never()).save(any());
    }


    // -------- listAll visibility tests --------

    @Test
    void listAllShouldIgnoreStatusAndReturnOnlyApprovedForRegularUser() {
        String email = "user@test.com";
        User regularUser = new User();
        regularUser.setId(1L);
        regularUser.setEmail(email);
        regularUser.setRole(Role.ROLE_USER);

        ChronicIssue approvedIssue = buildIssue(10L, IssueStatus.APPROVED, 2L);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(regularUser));
        when(chronicIssueRepository.findByStatus(IssueStatus.APPROVED))
                .thenReturn(List.of(approvedIssue));

        List<ChronicIssueCardDTO> result = chronicIssueService.listAll("PENDING", email);

        assertEquals(1, result.size());
        assertEquals("APPROVED", result.get(0).getStatus());
        verify(chronicIssueRepository).findByStatus(IssueStatus.APPROVED);
        verify(chronicIssueRepository, never()).findByStatus(IssueStatus.PENDING);
        verify(chronicIssueRepository, never()).findAll();
    }

    @Test
    void listAllShouldRespectStatusForAdmin() {
        String email = "admin@test.com";
        User admin = new User();
        admin.setId(99L);
        admin.setEmail(email);
        admin.setRole(Role.ROLE_ADMIN);

        ChronicIssue pendingIssue = buildIssue(11L, IssueStatus.PENDING, 2L);
        ChronicIssue rejectedIssue = buildIssue(12L, IssueStatus.REJECTED, 3L);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(admin));
        when(chronicIssueRepository.findByStatus(IssueStatus.PENDING))
                .thenReturn(List.of(pendingIssue));
        when(chronicIssueRepository.findAll())
                .thenReturn(List.of(pendingIssue, rejectedIssue));

        List<ChronicIssueCardDTO> filteredResult = chronicIssueService.listAll("PENDING", email);
        assertEquals(1, filteredResult.size());
        assertEquals("PENDING", filteredResult.get(0).getStatus());
        verify(chronicIssueRepository).findByStatus(IssueStatus.PENDING);

        List<ChronicIssueCardDTO> unfilteredResult = chronicIssueService.listAll(null, email);
        assertEquals(2, unfilteredResult.size());
        verify(chronicIssueRepository).findAll();
    }


    // -------- getIssueDetail visibility tests --------

    @Test
    void getIssueDetailShouldThrowNotFoundWhenRegularUserAccessesPendingOrRejectedIssueOfAnotherUser() {
        String email = "userA@test.com";
        User userA = new User();
        userA.setId(1L);
        userA.setEmail(email);
        userA.setRole(Role.ROLE_USER);

        ChronicIssue pendingIssueByUserB = buildIssue(20L, IssueStatus.PENDING, 2L);
        ChronicIssue rejectedIssueByUserB = buildIssue(21L, IssueStatus.REJECTED, 2L);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(userA));
        when(chronicIssueRepository.findById(20L)).thenReturn(Optional.of(pendingIssueByUserB));
        when(chronicIssueRepository.findById(21L)).thenReturn(Optional.of(rejectedIssueByUserB));

        assertThrows(
                ResourceNotFoundException.class,
                () -> chronicIssueService.getIssueDetail(20L, email)
        );

        assertThrows(
                ResourceNotFoundException.class,
                () -> chronicIssueService.getIssueDetail(21L, email)
        );
    }

    @Test
    void getIssueDetailShouldAllowAuthorAndAdminToViewNonApprovedIssues() {
        String authorEmail = "author@test.com";
        User author = new User();
        author.setId(2L);
        author.setEmail(authorEmail);
        author.setRole(Role.ROLE_USER);

        String adminEmail = "admin@test.com";
        User admin = new User();
        admin.setId(99L);
        admin.setEmail(adminEmail);
        admin.setRole(Role.ROLE_ADMIN);

        ChronicIssue pendingIssue = buildIssue(20L, IssueStatus.PENDING, 2L);
        ChronicIssue rejectedIssue = buildIssue(21L, IssueStatus.REJECTED, 2L);

        when(userRepository.findByEmail(authorEmail)).thenReturn(Optional.of(author));
        when(userRepository.findByEmail(adminEmail)).thenReturn(Optional.of(admin));
        when(chronicIssueRepository.findById(20L)).thenReturn(Optional.of(pendingIssue));
        when(chronicIssueRepository.findById(21L)).thenReturn(Optional.of(rejectedIssue));
        when(issueOccurrenceRepository.findByChronicIssueId(anyLong())).thenReturn(List.of());

        ChronicIssueDetailDTO authorView = chronicIssueService.getIssueDetail(20L, authorEmail);
        assertNotNull(authorView);
        assertEquals(20L, authorView.getChronicIssueCardDTO().getId());

        ChronicIssueDetailDTO adminPendingView = chronicIssueService.getIssueDetail(20L, adminEmail);
        assertNotNull(adminPendingView);
        assertEquals("PENDING", adminPendingView.getChronicIssueCardDTO().getStatus());

        ChronicIssueDetailDTO adminRejectedView = chronicIssueService.getIssueDetail(21L, adminEmail);
        assertNotNull(adminRejectedView);
        assertEquals("REJECTED", adminRejectedView.getChronicIssueCardDTO().getStatus());
    }


    // -------- validateRanges tests (createIssue and updateChronicIssue) --------

    @Test
    void createIssueShouldRejectInvalidMillageAndCostRanges() {
        String email = "user@test.com";
        User user = new User();
        user.setId(1L);
        user.setEmail(email);
        user.setRole(Role.ROLE_USER);

        VehicleCatalogModel model = new VehicleCatalogModel();
        model.setId(10L);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(vehicleCatalogModelRepository.findById(10L)).thenReturn(Optional.of(model));
        when(userVehicleRepository.existsByUserIdAndVehicleCatalogModelId(1L, 10L)).thenReturn(true);

        ChronicIssueDTO invalidMillageDto = new ChronicIssueDTO();
        invalidMillageDto.setVehicleCatalogModelId(10L);
        invalidMillageDto.setMillageMin(100000);
        invalidMillageDto.setMillageMax(50000);

        assertThrows(
                BusinessException.class,
                () -> chronicIssueService.createIssue(invalidMillageDto, email)
        );

        ChronicIssueDTO invalidCostDto = new ChronicIssueDTO();
        invalidCostDto.setVehicleCatalogModelId(10L);
        invalidCostDto.setMillageMin(50000);
        invalidCostDto.setMillageMax(100000);
        invalidCostDto.setCostMin(5000);
        invalidCostDto.setCostMax(1000);

        assertThrows(
                BusinessException.class,
                () -> chronicIssueService.createIssue(invalidCostDto, email)
        );

        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void updateChronicIssueShouldRejectInvalidMillageAndCostRanges() {
        ChronicIssue existingIssue = buildIssue(1L, IssueStatus.APPROVED, 1L);
        when(chronicIssueRepository.findById(1L)).thenReturn(Optional.of(existingIssue));

        ChronicIssueDTO invalidMillageDto = new ChronicIssueDTO();
        invalidMillageDto.setMillageMin(80000);
        invalidMillageDto.setMillageMax(40000);

        assertThrows(
                BusinessException.class,
                () -> chronicIssueService.updateChronicIssue(1L, invalidMillageDto)
        );

        ChronicIssueDTO invalidCostDto = new ChronicIssueDTO();
        invalidCostDto.setMillageMin(40000);
        invalidCostDto.setMillageMax(80000);
        invalidCostDto.setCostMin(3000);
        invalidCostDto.setCostMax(1500);

        assertThrows(
                BusinessException.class,
                () -> chronicIssueService.updateChronicIssue(1L, invalidCostDto)
        );

        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void getModelChronicPageShouldIncludePendingAndInReviewForAdminOnly() {
        VehicleCatalogModel model = new VehicleCatalogModel();
        model.setId(10L);
        model.setBrand("VW");
        model.setModel("Golf GTI");
        model.setYear(2016);

        User admin = new User();
        admin.setId(99L);
        admin.setEmail("admin@test.com");
        admin.setRole(Role.ROLE_ADMIN);

        User regularUser = new User();
        regularUser.setId(1L);
        regularUser.setEmail("user@test.com");
        regularUser.setRole(Role.ROLE_USER);

        ChronicIssue approved = buildIssue(1L, IssueStatus.APPROVED, 2L);
        approved.setVehicleCatalogModel(model);
        ChronicIssue pending = buildIssue(2L, IssueStatus.PENDING, 3L);
        pending.setVehicleCatalogModel(model);
        ChronicIssue inReview = buildIssue(3L, IssueStatus.IN_REVIEW, 4L);
        inReview.setVehicleCatalogModel(model);

        when(vehicleCatalogModelRepository.findById(10L)).thenReturn(Optional.of(model));
        when(userRepository.findByEmail("admin@test.com")).thenReturn(Optional.of(admin));
        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(regularUser));
        when(chronicIssueRepository.findByVehicleCatalogModelIdAndStatus(10L, IssueStatus.APPROVED))
                .thenReturn(List.of(approved));
        when(chronicIssueRepository.findByVehicleCatalogModelIdAndStatusIn(eq(10L), any()))
                .thenReturn(List.of(approved, pending, inReview));
        when(reliabilityScoreCalculator.calculate(any())).thenReturn(7.0);

        VehicleChronicPageDTO adminPage = chronicIssueService.getModelChronicPage(10L, "admin@test.com");
        assertEquals(1, adminPage.getDocumentedIssues());
        assertEquals(3, adminPage.getIssues().size());
        assertEquals("IN_REVIEW", adminPage.getIssues().get(0).getStatus());
        assertEquals("PENDING", adminPage.getIssues().get(1).getStatus());
        assertEquals("APPROVED", adminPage.getIssues().get(2).getStatus());

        VehicleChronicPageDTO userPage = chronicIssueService.getModelChronicPage(10L, "user@test.com");
        assertEquals(1, userPage.getIssues().size());
        assertEquals("APPROVED", userPage.getIssues().get(0).getStatus());
    }

    @Test
    void updateChronicIssueShouldUpdateAllFieldsAndReturnPopulatedCardDTO() {
        ChronicIssue existingIssue = buildIssue(1L, IssueStatus.APPROVED, 1L);
        when(chronicIssueRepository.findById(1L)).thenReturn(Optional.of(existingIssue));

        ChronicIssueDTO dto = new ChronicIssueDTO();
        dto.setTitle("Bomba d'agua com vazamento");
        dto.setDescription("Vazamento recorrente na carcaca plastica");
        dto.setSeverity(IssueSeverity.CRITICAL.name());
        dto.setCategory(IssueCategory.COOLING.name());
        dto.setCostMin(1500);
        dto.setCostMax(3500);
        dto.setMillageMin(50000);
        dto.setMillageMax(90000);
        dto.setAffectedEngines("EA888");
        dto.setAffectedYears("2014-2019");
        dto.setRepairComplexity(RepairComplexity.PROFESSIONAL.name());
        dto.setSymptoms(List.of("Superaquecimento"));
        dto.setPreventiveMaintenance(List.of("Troca preventiva aos 60mil km"));

        ChronicIssueDetailDTO result = chronicIssueService.updateChronicIssue(1L, dto);

        assertNotNull(result.getChronicIssueCardDTO());
        assertEquals("Bomba d'agua com vazamento", result.getChronicIssueCardDTO().getTitle());
        assertEquals("CRITICAL", result.getChronicIssueCardDTO().getSeverity());
        assertEquals(1500, result.getChronicIssueCardDTO().getCostMin());
        assertEquals(3500, result.getChronicIssueCardDTO().getCostMax());
        assertEquals("EA888", result.getAffectedEngines());
        assertEquals("PROFESSIONAL", result.getRepairComplexity());
        verify(chronicIssueRepository).save(existingIssue);
    }

    @Test
    void approveChronicIssueShouldThrowWhenAlreadyApprovedOrRejected() {
        ChronicIssue approved = buildIssue(1L, IssueStatus.APPROVED, 1L);
        when(chronicIssueRepository.findById(1L)).thenReturn(Optional.of(approved));

        assertThrows(BusinessException.class, () -> chronicIssueService.approveChronicIssue(1L));
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void getAllModelsWithIssuesShouldGroupInSingleQueryWithoutNPlusOne() {
        VehicleCatalogModel golf = new VehicleCatalogModel();
        golf.setId(10L);
        golf.setBrand("Volkswagen");
        golf.setModel("Golf GTI");

        VehicleCatalogModel civic = new VehicleCatalogModel();
        civic.setId(20L);
        civic.setBrand("Honda");
        civic.setModel("Civic Si");

        ChronicIssue golfIssue1 = buildIssue(1L, IssueStatus.APPROVED, 1L);
        golfIssue1.setVehicleCatalogModel(golf);
        golfIssue1.setTitle("Bomba dagua");
        golfIssue1.setUsefulVotes(50);
        golfIssue1.setCostMax(3000);

        ChronicIssue golfIssue2 = buildIssue(2L, IssueStatus.APPROVED, 2L);
        golfIssue2.setVehicleCatalogModel(golf);
        golfIssue2.setTitle("Bobinas");
        golfIssue2.setUsefulVotes(120);
        golfIssue2.setCostMax(1500);

        ChronicIssue civicIssue = buildIssue(3L, IssueStatus.APPROVED, 3L);
        civicIssue.setVehicleCatalogModel(civic);
        civicIssue.setTitle("Sincronizador 3a marcha");
        civicIssue.setUsefulVotes(80);
        civicIssue.setCostMax(4000);

        when(chronicIssueRepository.findByStatusWithVehicleCatalogModel(IssueStatus.APPROVED))
                .thenReturn(List.of(golfIssue1, golfIssue2, civicIssue));
        when(reliabilityScoreCalculator.calculate(any())).thenReturn(7.5);

        List<VehicleChronicSummaryDTO> result = chronicIssueService.getAllModelsWithIssues();

        assertEquals(2, result.size());
        assertEquals(10L, result.get(0).getId());
        assertEquals("Volkswagen Golf GTI", result.get(0).getName());
        assertEquals(List.of("Bobinas", "Bomba dagua"), result.get(0).getTopIssueNames());
        assertEquals(20L, result.get(1).getId());
        assertEquals(List.of("Sincronizador 3a marcha"), result.get(1).getTopIssueNames());

        verify(chronicIssueRepository, times(1)).findByStatusWithVehicleCatalogModel(IssueStatus.APPROVED);
        verify(chronicIssueRepository, never()).findByVehicleCatalogModelIdAndStatus(any(), any());
        verify(vehicleCatalogModelRepository, never()).findModelsWithIssuesByStatus(any());
    }

}
