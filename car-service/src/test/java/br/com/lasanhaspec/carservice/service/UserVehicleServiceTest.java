package br.com.lasanhaspec.carservice.service;

import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.domain.models.UserVehicle;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import br.com.lasanhaspec.carservice.dto.CreateUserVehicleDTO;
import br.com.lasanhaspec.carservice.dto.VehicleCardDTO;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.infrastructure.storage.StorageService;
import br.com.lasanhaspec.carservice.repository.UserRepository;
import br.com.lasanhaspec.carservice.repository.UserVehicleRepository;
import br.com.lasanhaspec.carservice.repository.VehicleCatalogRepository;
import br.com.lasanhaspec.carservice.repository.VehicleImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserVehicleServiceTest {

    @Mock private UserVehicleRepository userVehicleRepository;
    @Mock private VehicleImageRepository vehicleImageRepository;
    @Mock private StorageService storageService;
    @Mock private VehicleCatalogRepository vehicleCatalogRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks
    private UserVehicleService userVehicleService;

    private User viewer;
    private VehicleCatalogModel model;

    @BeforeEach
    void setUp() {
        viewer = new User();
        viewer.setId(1L);
        viewer.setEmail("user@test.com");

        model = new VehicleCatalogModel();
        model.setId(10L);
        model.setBrand("BMW");
        model.setModel("325i");
        model.setYear(1995);
        model.setEngineCode("M50B25");
        model.setFactoryHorsepower(192);
        model.setFactoryTorque(245);
        model.setFactoryWeight(1330);
    }

    private UserVehicle buildVehicle(Long id, Long ownerId, boolean active) {
        UserVehicle v = new UserVehicle();
        v.setId(id);
        v.setUserId(ownerId);
        v.setActive(active);
        v.setNickname("E36 Turbo");
        v.setVehicleCatalogModel(model);
        v.setCurrentHorsePower(320);
        v.setCurrentTorque(420);
        v.setCurrentWeight(1280);
        return v;
    }

    @Test
    void shouldAllowReadingActiveVehicleOfAnotherUserWithOwnedFalse() {
        UserVehicle otherActiveVehicle = buildVehicle(1L, 2L, true);

        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(viewer));
        when(userVehicleRepository.findById(1L)).thenReturn(Optional.of(otherActiveVehicle));

        VehicleCardDTO dto = userVehicleService.getVehicleByIdForAuthenticatedUser(1L, "user@test.com");

        assertNotNull(dto);
        assertEquals("E36 Turbo", dto.getName());
        assertEquals(1995, dto.getYear());
        assertEquals(10L, dto.getVehicleCatalogModelId());
        assertEquals(Boolean.FALSE, dto.getOwnedByCurrentUser());
    }

    @Test
    void shouldThrowWhenUserTriesToReadInactiveVehicleOfAnotherUser() {
        UserVehicle otherInactiveVehicle = buildVehicle(1L, 2L, false);

        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(viewer));
        when(userVehicleRepository.findById(1L)).thenReturn(Optional.of(otherInactiveVehicle));

        assertThrows(BusinessException.class,
                () -> userVehicleService.getVehicleByIdForAuthenticatedUser(1L, "user@test.com"));
    }

    @Test
    void shouldThrowWhenUserTriesToUpdateAnotherUsersVehicle() {
        UserVehicle otherActiveVehicle = buildVehicle(1L, 2L, true);
        CreateUserVehicleDTO dto = new CreateUserVehicleDTO();
        dto.setVehicleCatalogModelId(10L);
        dto.setNickName("Hack");

        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(viewer));
        when(userVehicleRepository.findById(1L)).thenReturn(Optional.of(otherActiveVehicle));

        assertThrows(BusinessException.class,
                () -> userVehicleService.updateVehicleFromAuthenticatedUser(1L, dto, "user@test.com"));
        verify(userVehicleRepository, never()).save(any());
    }

    @Test
    void shouldThrowWhenUserTriesToDeleteAnotherUsersVehicle() {
        UserVehicle otherActiveVehicle = buildVehicle(1L, 2L, true);

        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(viewer));
        when(userVehicleRepository.findById(1L)).thenReturn(Optional.of(otherActiveVehicle));

        assertThrows(BusinessException.class,
                () -> userVehicleService.deleteVehicleFromAuthenticatedUser(1L, "user@test.com"));
        verify(userVehicleRepository, never()).delete(any());
    }
}
