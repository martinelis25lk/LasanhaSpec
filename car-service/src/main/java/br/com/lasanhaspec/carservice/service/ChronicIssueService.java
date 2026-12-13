package br.com.lasanhaspec.carservice.service;

import br.com.lasanhaspec.carservice.domain.enums.Role;
import br.com.lasanhaspec.carservice.domain.enums.*;
import br.com.lasanhaspec.carservice.domain.models.*;
import br.com.lasanhaspec.carservice.dto.*;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.repository.*;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class ChronicIssueService {


    private final ChronicIssueRepository chronicIssueRepository;
    private final VehicleCatalogRepository vehicleCatalogRepository;
    private final IssueOccurrenceRepository issueOccurrenceRepository;
    private final ReliabilityScoreCalculator reliabilityScoreCalculator;
    private final UserVehicleRepository userVehicleRepository;
    private final UserRepository userRepository;
    private static final Logger log = LoggerFactory.getLogger(ChronicIssueService.class);



    public ChronicIssueService(
            ChronicIssueRepository chronicIssueRepository,
            VehicleCatalogRepository vehicleCatalogRepository,
            IssueOccurrenceRepository issueOccurrenceRepository,
            ReliabilityScoreCalculator reliabilityScoreCalculator,
            UserVehicleRepository userVehicleRepository,
            UserRepository userRepository
    ){
        this.chronicIssueRepository = chronicIssueRepository;
        this.vehicleCatalogRepository = vehicleCatalogRepository;
        this.issueOccurrenceRepository = issueOccurrenceRepository;
        this.reliabilityScoreCalculator = reliabilityScoreCalculator;
        this.userVehicleRepository = userVehicleRepository;
        this.userRepository = userRepository;

    }




    //criar um novo cronico
    public Long createIssue(ChronicIssueDTO chronicIssueDTO, String email){



        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        VehicleCatalogModel model = vehicleCatalogRepository
                .findById(chronicIssueDTO.getVehicleCatalogModelId())
                .orElseThrow(() -> new ResourceNotFoundException("catalog vehicle not found"));

        boolean userHasThisModel = userVehicleRepository
                .existsByUserIdAndVehicleCatalogModelId(user.getId(), model.getId());


        boolean isAdmin = user.getRole() == Role.ROLE_ADMIN; // ajuste o nome do enum/campo conforme o seu User


        if (!userHasThisModel && !isAdmin) {
            throw new BusinessException("You must have this vehicle model in your garage to create a chronic issue");
        }

        validateRanges(chronicIssueDTO);

        //cria a entidade nova

        log.info("User {} created chronic issue '{}' for vehicle model {}",
                email, user.getFullName(), model.getId());

        ChronicIssue chronic = new ChronicIssue();

        chronic.setVehicleCatalogModel(model);
        chronic.setTitle(chronicIssueDTO.getTitle());
        chronic.setDescription(chronicIssueDTO.getDescription());
        chronic.setSeverity(IssueSeverity.valueOf(chronicIssueDTO.getSeverity()));
        chronic.setStatus(isAdmin ? IssueStatus.APPROVED : IssueStatus.PENDING);
        chronic.setIssueCategory(IssueCategory.valueOf(chronicIssueDTO.getCategory()));
        chronic.setMillageMax(chronicIssueDTO.getMillageMax());
        chronic.setMillageMin(chronicIssueDTO.getMillageMin());
        chronic.setCostMax(chronicIssueDTO.getCostMax());
        chronic.setCostMin(chronicIssueDTO.getCostMin());
        chronic.setAffectedEngines(chronicIssueDTO.getAffectedEngines());
        chronic.setAffectedYears(chronicIssueDTO.getAffectedYears());
        chronic.setRepairComplexity(RepairComplexity.valueOf(chronicIssueDTO.getRepairComplexity()));
        chronic.setSymptoms(chronicIssueDTO.getSymptoms());
        chronic.setPreventiveMaintenance(chronicIssueDTO.getPreventiveMaintenance());
        chronic.setCreatedByUserId(user.getId());

        return chronicIssueRepository.save(chronic).getId();


    }



    public ChronicIssueDetailDTO updateChronicIssue(Long id, ChronicIssueDTO  dto){
        ChronicIssue chronicIssue = chronicIssueRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("chronic issue not found"));

        validateRanges(dto);

        chronicIssue.setTitle(dto.getTitle());
        chronicIssue.setDescription(dto.getDescription());
        chronicIssue.setSeverity(IssueSeverity.valueOf(dto.getSeverity()));
        chronicIssue.setIssueCategory(IssueCategory.valueOf(dto.getCategory()));
        chronicIssue.setCostMin(dto.getCostMin());
        chronicIssue.setCostMax(dto.getCostMax());
        chronicIssue.setMillageMin(dto.getMillageMin());
        chronicIssue.setMillageMax(dto.getMillageMax());
        chronicIssue.setSymptoms(dto.getSymptoms());
        chronicIssue.setAffectedEngines(dto.getAffectedEngines());
        chronicIssue.setAffectedYears(dto.getAffectedYears());
        chronicIssue.setRepairComplexity(RepairComplexity.valueOf(dto.getRepairComplexity()));
        chronicIssue.setPreventiveMaintenance(dto.getPreventiveMaintenance());

        chronicIssueRepository.save(chronicIssue);

        ChronicIssueDetailDTO chronicIssueDetailDTO = new ChronicIssueDetailDTO();

        chronicIssueDetailDTO.setChronicIssueCardDTO(mapToCardDTO(chronicIssue));
        chronicIssueDetailDTO.setRepairComplexity(chronicIssue.getRepairComplexity());
        chronicIssueDetailDTO.setAffectedYears(chronicIssue.getAffectedYears());
        chronicIssueDetailDTO.setAffectedEngines(chronicIssue.getAffectedEngines());
        chronicIssueDetailDTO.setSymptoms(chronicIssue.getSymptoms());
        chronicIssueDetailDTO.setPreventiveMaintenance(chronicIssue.getPreventiveMaintenance());


        return chronicIssueDetailDTO;

    }


    public void deleteIssue(Long id){
        ChronicIssue chronicIssue = chronicIssueRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("chronic issue not found"));

        chronicIssueRepository.delete(chronicIssue);

    }






    //private IssueStatus status;
    // PENDING, APPROVED, REJECTED

    public void approveChronicIssue(Long id){

        ChronicIssue chronicIssue = chronicIssueRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("issue not found"));

        if (chronicIssue.getStatus() != IssueStatus.IN_REVIEW
                && chronicIssue.getStatus() != IssueStatus.PENDING) {
            throw new BusinessException("Only pending or in review issues can be approved");
        }

        chronicIssue.setStatus(IssueStatus.APPROVED);
        chronicIssueRepository.save(chronicIssue);
    }


    public void rejectChronicIssue(Long id){
        ChronicIssue chronicIssue = chronicIssueRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("issue not found"));

        if (chronicIssue.getStatus() != IssueStatus.IN_REVIEW
                && chronicIssue.getStatus() != IssueStatus.PENDING) {
            throw new BusinessException("Only pending or in review issues can be rejected");
        }

        chronicIssue.setStatus(IssueStatus.REJECTED);
        chronicIssueRepository.save(chronicIssue);

    }





    //lista todos os modelos q tem cronicos aprovados em 1 unica query (sem N+1)
    public List<VehicleChronicSummaryDTO> getAllModelsWithIssues() {
        List<ChronicIssue> approvedIssues =
                chronicIssueRepository.findByStatusWithVehicleCatalogModel(IssueStatus.APPROVED);

        if (approvedIssues.isEmpty()) {
            return List.of();
        }

        Map<Long, List<ChronicIssue>> issuesByModelId = approvedIssues.stream()
                .filter(ci -> ci.getVehicleCatalogModel() != null)
                .collect(Collectors.groupingBy(
                        ci -> ci.getVehicleCatalogModel().getId(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        return issuesByModelId.values().stream().map(issues -> {
            VehicleCatalogModel model = issues.get(0).getVehicleCatalogModel();

            Double reliabilityScore = reliabilityScoreCalculator.calculate(issues);
            Double criticalFailureRate = calculateCriticalFailureRate(issues);
            Double avgAnnualCost = calculateAvgAnualCost(issues);

            List<String> topIssueNames = issues.stream()
                    .sorted((a, b) -> Integer.compare(b.getUsefulVotes(), a.getUsefulVotes()))
                    .limit(3)
                    .map(ChronicIssue::getTitle)
                    .toList();

            VehicleChronicSummaryDTO dto = new VehicleChronicSummaryDTO();
            dto.setId(model.getId());
            dto.setName(model.getBrand() + " " + model.getModel());
            dto.setImageUrl(null);
            dto.setReliabilityScore(reliabilityScore);
            dto.setAvgAnnualCost(avgAnnualCost);
            dto.setCriticalFailureRate(criticalFailureRate);
            dto.setTopIssueNames(topIssueNames);

            return dto;
        }).toList();
    }





    // detalhe de um cronico em especifico
    public ChronicIssueDetailDTO getIssueDetail(Long issueId, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        ChronicIssue chronicIssue = chronicIssueRepository.findById(issueId)
                .orElseThrow(() -> new ResourceNotFoundException("chronic issue not found"));

        if (chronicIssue.getStatus() != IssueStatus.APPROVED) {
            boolean isAdmin = user.getRole() == Role.ROLE_ADMIN;
            boolean isAuthor = Objects.equals(chronicIssue.getCreatedByUserId(), user.getId());
            if (!isAdmin && !isAuthor) {
                throw new ResourceNotFoundException("chronic issue not found");
            }
        }

        //  1. mapear para card
        ChronicIssueCardDTO cardDTO = mapToCardDTO(chronicIssue);

        //  2. buscar occurrences
        List<IssueOcurrence> occurrences = issueOccurrenceRepository
                .findByChronicIssueId(issueId);

        //  3. mapear occurrences
        List<OccurrenceReportDTO> occurrenceDTOs = occurrences.stream()
                .map(occurrence -> {
                    OccurrenceReportDTO dto = new OccurrenceReportDTO();
                    dto.setMillageAtOccurrence(occurrence.getMillageAtOccurrence());
                    dto.setRepairCost(occurrence.getRepairCost());
                    dto.setDescription(occurrence.getDescription());
                    return dto;
                })
                .toList();

        //  4. montar DTO final
        ChronicIssueDetailDTO detailDTO = new ChronicIssueDetailDTO();

        detailDTO.setChronicIssueCardDTO(cardDTO);
        detailDTO.setSymptoms(chronicIssue.getSymptoms());
        detailDTO.setPreventiveMaintenance(chronicIssue.getPreventiveMaintenance());
        detailDTO.setAffectedEngines(chronicIssue.getAffectedEngines());
        detailDTO.setAffectedYears(chronicIssue.getAffectedYears());
        detailDTO.setRepairComplexity(chronicIssue.getRepairComplexity());

        // importante: você precisa ter esse campo no DTO
        detailDTO.setOccurrenceReports(occurrenceDTOs);

        return detailDTO;
    }




    //pagina completa de um modelo com seus cronicos
    public VehicleChronicPageDTO getModelChronicPage(Long vehicleId){
        return getModelChronicPage(vehicleId, null);
    }

    public VehicleChronicPageDTO getModelChronicPage(Long vehicleId, String email){

        //1 - busca o modelo
        VehicleCatalogModel model = vehicleCatalogRepository
                .findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("model from vehicle not found"));

        boolean isAdmin = email != null && userRepository.findByEmail(email)
                .map(u -> u.getRole() == Role.ROLE_ADMIN)
                .orElse(false);

        //2 - busca os cronicos aprovados desse modelo (base das metricas publicas)
        List<ChronicIssue> approvedIssues =
                chronicIssueRepository.findByVehicleCatalogModelIdAndStatus(vehicleId, IssueStatus.APPROVED);

        // Para admin, tambem inclui PENDING e IN_REVIEW para permitir moderacao na pagina do modelo
        List<ChronicIssue> displayedIssues = isAdmin
                ? chronicIssueRepository.findByVehicleCatalogModelIdAndStatusIn(
                        vehicleId,
                        List.of(IssueStatus.IN_REVIEW, IssueStatus.PENDING, IssueStatus.APPROVED))
                        .stream()
                        .sorted((a, b) -> Integer.compare(moderationOrder(a.getStatus()), moderationOrder(b.getStatus())))
                        .toList()
                : approvedIssues;

        //3 - calcula as métricas sobre os cronicos aprovados
        Double reliabilityScore = reliabilityScoreCalculator.calculate(approvedIssues);
        Double criticalFailureRate = calculateCriticalFailureRate(approvedIssues);
        Double avgAnnualCost = calculateAvgAnualCost(approvedIssues);

        //4 - mapeia cada ChronicIssue para ChronicIssueCardDTO
        List<ChronicIssueCardDTO> issueDTOs = displayedIssues.stream()
                .map(this::mapToCardDTO)
                .toList();

        VehicleChronicPageDTO dto = new VehicleChronicPageDTO();

        dto.setName(model.getBrand() + " " + model.getModel());
        dto.setYear(model.getYear());
        dto.setDocumentedIssues(approvedIssues.size());
        dto.setReliabilityScore(reliabilityScore);
        dto.setAvgAnnualCost(avgAnnualCost);
        dto.setCriticalFailureRate(criticalFailureRate);
        dto.setIssues(issueDTOs);

        return dto;
    }

    private int moderationOrder(IssueStatus status) {
        if (status == IssueStatus.IN_REVIEW) return 0;
        if (status == IssueStatus.PENDING) return 1;
        if (status == IssueStatus.APPROVED) return 2;
        return 3;
    }


    public List<ChronicIssueCardDTO> listAll(String status, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        boolean isAdmin = user.getRole() == Role.ROLE_ADMIN;

        if (!isAdmin) {
            return chronicIssueRepository.findByStatus(IssueStatus.APPROVED)
                    .stream()
                    .map(this::mapToCardDTO)
                    .toList();
        }

        List<ChronicIssue> issues;

        if (status == null || status.isBlank()) {
            issues = chronicIssueRepository.findAll();
        } else {
            IssueStatus parsedStatus;
            try {
                parsedStatus = IssueStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new BusinessException("Status invalido: " + status);
            }
            issues = chronicIssueRepository.findByStatus(parsedStatus);
        }

        return issues.stream().map(this::mapToCardDTO).toList();
    }

    private ChronicIssueCardDTO mapToCardDTO(ChronicIssue issue) {
        ChronicIssueCardDTO dto = new ChronicIssueCardDTO();
        dto.setId(issue.getId());
        dto.setTitle(issue.getTitle());
        dto.setDescription(issue.getDescription());
        dto.setSeverity(issue.getSeverity().name());
        dto.setStatus(issue.getStatus().name());
        dto.setCostMin(issue.getCostMin());
        dto.setCostMax(issue.getCostMax());
        dto.setMillageMin(issue.getMillageMin());
        dto.setMillageMax(issue.getMillageMax());
        dto.setOccurrences(issue.getOccurrences());
        dto.setUsefulVotes(issue.getUsefulVotes());
        dto.setNotUsefulVotes(issue.getNotUsefulVotes());
        if (issue.getVehicleCatalogModel() != null) {
            VehicleCatalogModel model = issue.getVehicleCatalogModel();
            dto.setVehicleModelId(model.getId());
            String modelName = model.getBrand() + " " + model.getModel()
                    + (model.getYear() != null ? " " + model.getYear() : "");
            dto.setVehicleModelName(modelName.trim());
        }
        return dto;
    }






    //registrar ocorrencia
    public void reportOccurrence(Long issueId, ReportOccurrenceRequestDTO dto, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        ChronicIssue issue = chronicIssueRepository.findById(issueId)
                .orElseThrow(() -> new ResourceNotFoundException("Issue not found"));

        UserVehicle vehicle = userVehicleRepository.findById(dto.getVehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("vehicle not found"));

        if (!Objects.equals(vehicle.getUserId(), user.getId())) {
            throw new ResourceNotFoundException("vehicle not found");
        }

        if (!vehicle.getVehicleCatalogModel().getId()
                .equals(issue.getVehicleCatalogModel().getId())) {
            throw new BusinessException("vehicle from uservehicle and issue vehicle do not match");
        }

        if (issueOccurrenceRepository.existsByChronicIssueIdAndUserVehicleId(issueId, dto.getVehicleId())) {
            throw new BusinessException("occurrence already registered to this vehicle");
        }

        IssueOcurrence occurrence = new IssueOcurrence();
        occurrence.setChronicIssue(issue);
        occurrence.setUserVehicle(vehicle);
        occurrence.setMillageAtOccurrence(dto.getMillageAtOccurrence());
        occurrence.setRepairCost(dto.getRepairCost());
        occurrence.setDescription(dto.getDescription());

        issueOccurrenceRepository.save(occurrence);

        issue.setOccurrences(issue.getOccurrences() + 1);
        chronicIssueRepository.save(issue);
    }

    private void validateRanges(ChronicIssueDTO dto) {
        if (dto.getMillageMin() != null && dto.getMillageMax() != null
                && dto.getMillageMin() > dto.getMillageMax()) {
            throw new BusinessException("millageMin cannot be greater than millageMax");
        }
        if (dto.getCostMin() != null && dto.getCostMax() != null
                && dto.getCostMin() > dto.getCostMax()) {
            throw new BusinessException("costMin cannot be greater than costMax");
        }
    }



    private Double calculateCriticalFailureRate(List<ChronicIssue> issues){


        if(issues == null || issues.isEmpty()) {
            return 0.0;
        }

        long criticalCount = issues.stream()
                .filter(issue -> issue.getSeverity() == IssueSeverity.CRITICAL)
                .count();

        return (criticalCount * 100.0)/ issues.size();

    }


    private Double calculateAvgAnualCost(List<ChronicIssue> issues){

        if(issues == null || issues.isEmpty()){
            return 0.0;

        }

        return  issues.stream()
                .map(ChronicIssue::getCostMax)
                .filter(Objects::nonNull)
                .mapToDouble(Integer::doubleValue)
                .average()
                .orElse(0.0);

    }






    // 1 - contar total de issues
    // 2 - contar quantos tem severity critical
    // 3 - fazer a divisão e multiplicar por 100










//issuevote - esse problema é util ou relevante? qqr usuario pode votar

    //issueOccurrence - "eu tive esse problema no meu carro" usuario registra ua ocorrencia real
    // é o botão "i experienced this issue"




}
