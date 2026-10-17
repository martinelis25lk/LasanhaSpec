package br.com.lasanhaspec.carservice.service;


import br.com.lasanhaspec.carservice.domain.enums.AspirationType;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import br.com.lasanhaspec.carservice.dto.CreateVehicleCatalogModelDTO;
import br.com.lasanhaspec.carservice.dto.VehicleCatalogDTO;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.repository.VehicleCatalogRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class VehicleCatalogService {


    private final VehicleCatalogRepository vehicleCatalogRepository;

    public VehicleCatalogService(VehicleCatalogRepository vehicleCatalogRepository){
        this.vehicleCatalogRepository = vehicleCatalogRepository;
    }


    public VehicleCatalogModel save(VehicleCatalogModel vehicleCatalogModel){
        return vehicleCatalogRepository.save(vehicleCatalogModel);
    }

    public VehicleCatalogModel create(CreateVehicleCatalogModelDTO dto) {
        VehicleCatalogModel vehicle = new VehicleCatalogModel();
        applyDto(vehicle, dto);
        return vehicleCatalogRepository.save(vehicle);
    }


    public List<VehicleCatalogModel> findAll(){
        return vehicleCatalogRepository.findAll();
    }


    public VehicleCatalogModel findById(Long id){
        return vehicleCatalogRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("vehicleModel not found"));
    }


    public VehicleCatalogDTO updateVehicleCatalog(Long id, CreateVehicleCatalogModelDTO dto){
        //verifica se a entidade existe

        VehicleCatalogModel vehicle = vehicleCatalogRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("vehicle catalog model not found."));

        applyDto(vehicle, dto);

        vehicleCatalogRepository.save(vehicle);

        VehicleCatalogDTO vehicleCatalogDTO = new VehicleCatalogDTO();

        vehicleCatalogDTO.setId(vehicle.getId());
        vehicleCatalogDTO.setAspirationtype(vehicle.getAspirationType().name());
        vehicleCatalogDTO.setBrand(vehicle.getBrand());
        vehicleCatalogDTO.setYear(vehicle.getYear());
        vehicleCatalogDTO.setModel(vehicle.getModel());
        vehicleCatalogDTO.setFactoryTorque(vehicle.getFactoryTorque());
        vehicleCatalogDTO.setEngineCode(vehicle.getEngineCode());
        vehicleCatalogDTO.setFactoryHorsePower(vehicle.getFactoryHorsepower());

        return vehicleCatalogDTO;

    }


    private void applyDto(VehicleCatalogModel vehicle, CreateVehicleCatalogModelDTO dto) {
        vehicle.setBrand(dto.getBrand());
        vehicle.setModel(dto.getModel());
        vehicle.setYear(dto.getYear());
        vehicle.setEngineCode(dto.getEngineCode());
        vehicle.setFactoryHorsepower(dto.getFactoryHorsePower());
        vehicle.setFactoryTorque(dto.getFactoryTorque());
        vehicle.setFactoryWeight(dto.getFactoryWeight());
        vehicle.setAspirationType(parseAspirationType(dto.getAspirationType()));

        vehicle.setDisplacement(dto.getDisplacement());
        vehicle.setCylinderCount(dto.getCylinderCount());
        vehicle.setTopSpeed(dto.getTopSpeed());
        vehicle.setAcceleration0to100(dto.getAcceleration0to100());
        vehicle.setFuelType(dto.getFuelType());
        vehicle.setDriveType(dto.getDriveType());
        vehicle.setTransmissionType(dto.getTransmissionType());
        vehicle.setTransmissionModel(dto.getTransmissionModel());
        vehicle.setGearCount(dto.getGearCount());

        vehicle.setFipeBrandCode(dto.getFipeBrandCode());
        vehicle.setFipeModelCode(dto.getFipeModelCode());
        vehicle.setFipeYearCode(dto.getFipeYearCode());
    }

    private AspirationType parseAspirationType(String value) {
        if (value == null) {
            throw new BusinessException("Invalid aspiration type: null");
        }
        try {
            return AspirationType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Invalid aspiration type: " + value);
        }
    }


    public void deleteVehicleCatalogModel(Long id){
        VehicleCatalogModel vehicleCatalogModel = vehicleCatalogRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("vehicle catalog model not found"));

        vehicleCatalogRepository.delete(vehicleCatalogModel);


    }


}
