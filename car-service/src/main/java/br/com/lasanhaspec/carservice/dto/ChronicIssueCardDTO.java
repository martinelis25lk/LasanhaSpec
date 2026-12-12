package br.com.lasanhaspec.carservice.dto;

public class ChronicIssueCardDTO {



    private Long id;
    private Integer  occurrences, usefulVotes, notUsefulVotes;
    private String title;
    private Integer millageMin, millageMax, costMin, costMax;
    private String description, severity;
    private String preventiveMaintenance;
    private String status;
    private Long vehicleModelId;
    private String vehicleModelName;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getOccurrences() {
        return occurrences;
    }

    public void setOccurrences(Integer occurrences) {
        this.occurrences = occurrences;
    }

    public Integer getUsefulVotes() {
        return usefulVotes;
    }

    public void setUsefulVotes(Integer usefulVotes) {
        this.usefulVotes = usefulVotes;
    }

    public Integer getNotUsefulVotes() {
        return notUsefulVotes;
    }

    public void setNotUsefulVotes(Integer notUsefulVotes) {
        this.notUsefulVotes = notUsefulVotes;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Integer getMillageMin() {
        return millageMin;
    }

    public void setMillageMin(Integer millageMin) {
        this.millageMin = millageMin;
    }

    public Integer getMillageMax() {
        return millageMax;
    }

    public void setMillageMax(Integer millageMax) {
        this.millageMax = millageMax;
    }

    public Integer getCostMin() {
        return costMin;
    }

    public void setCostMin(Integer costMin) {
        this.costMin = costMin;
    }

    public Integer getCostMax() {
        return costMax;
    }

    public void setCostMax(Integer costMax) {
        this.costMax = costMax;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getVehicleModelId() {
        return vehicleModelId;
    }

    public void setVehicleModelId(Long vehicleModelId) {
        this.vehicleModelId = vehicleModelId;
    }

    public String getVehicleModelName() {
        return vehicleModelName;
    }

    public void setVehicleModelName(String vehicleModelName) {
        this.vehicleModelName = vehicleModelName;
    }
}
