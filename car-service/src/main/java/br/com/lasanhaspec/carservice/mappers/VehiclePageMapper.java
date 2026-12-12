package br.com.lasanhaspec.carservice.mappers;

import br.com.lasanhaspec.carservice.domain.models.CommunitySetup;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import br.com.lasanhaspec.carservice.dto.*;

import java.util.List;

public class VehiclePageMapper {




    public static VehiclePageDTO toDTO(VehicleCatalogModel vehicle,
                                       List<CommunitySetup> setups,
                                       FipeResponseDTO fipePrice){

        VehiclePageDTO dto = new VehiclePageDTO();


        dto.setVehicle(VehiclePageMapper.buildSummary(vehicle));

        dto.setTechnicalSpecs(buildSpecs(vehicle));
        dto.setCommunitySetups(buildCommunitySetups(setups));

        if(fipePrice!= null){
            dto.setFipeCode(fipePrice.getCodigoFipe());
            dto.setFipePrice(fipePrice.getValor());
            dto.setFipeReferenceMonth(fipePrice.getMesReferencia());
        }

        return dto;
    }







    private static VehicleSummaryDTO buildSummary(VehicleCatalogModel vehicle){
        VehicleSummaryDTO  summary = new VehicleSummaryDTO();

        summary.setBrand(vehicle.getBrand());
        summary.setModel(vehicle.getModel());
        summary.setYear(vehicle.getYear());
        summary.setId(vehicle.getId());
        summary.setEngineCode(vehicle.getEngineCode());
        summary.setAspirationType(vehicle.getAspirationType() != null ? vehicle.getAspirationType().name() : null);

        return summary;

    }



    private static TechnicalSpecsDTO buildSpecs(VehicleCatalogModel vehicle){

        TechnicalSpecsDTO specs = new TechnicalSpecsDTO();

        specs.setTransmissionType(vehicle.getTransmissionType() != null ? vehicle.getTransmissionType().name() : null
        );
        specs.setAspirationType(vehicle.getAspirationType() != null ? vehicle.getAspirationType().name() : null
        );
        specs.setFuelType(vehicle.getFuelType() != null ?   vehicle.getFuelType().name() : null
        );

        specs.setFactoryHorsepower(vehicle.getFactoryHorsepower());
        specs.setFactoryTorque(vehicle.getFactoryTorque());
        specs.setCylinderCount(vehicle.getCylinderCount());
        specs.setTopSpeed(vehicle.getTopSpeed());
        specs.setGearCount(vehicle.getGearCount());



        return specs;
    }


    private static List<CommunitySetupDTO> buildCommunitySetups(List<CommunitySetup> setups){
        return setups.stream()
                .map(setup ->{

                    CommunitySetupDTO dto = new CommunitySetupDTO();

                    dto.setId(setup.getId());
                    dto.setTargetHorsePower(setup.getTargetHorsePower());
                    dto.setTargetTorque(setup.getTargetTorque());
                    dto.setUsage(setup.getUsage() != null ? setup.getUsage().name() : null);
                    dto.setEngineStage(setup.getEngineStage() != null ? setup.getEngineStage().name() : null);
                    dto.setReliability(setup.getReliability() != null ? setup.getReliability().name() : null);
                    dto.setTargetAspirationType(setup.getTargetAspirationType() != null ? setup.getTargetAspirationType().name() : null);

                    return dto;


                })

                .toList();



    }





}
