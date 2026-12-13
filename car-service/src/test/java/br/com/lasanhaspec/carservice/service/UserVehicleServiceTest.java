package br.com.lasanhaspec.carservice.service;

import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.domain.models.UserVehicle;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import br.com.lasanhaspec.carservice.domain.models.VehicleImage;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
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

    @Test
    void shouldPaginateFeedAndHydrateImagesInSingleBatchQuery() {
        UserVehicle ownVehicle = buildVehicle(101L, 1L, true);
        UserVehicle otherVehicle = buildVehicle(102L, 2L, true);

        VehicleImage img1Secondary = new VehicleImage();
        img1Secondary.setUserVehicle(ownVehicle);
        img1Secondary.setImageUrl("https://seed.invalid/101-secondary.jpg");
        img1Secondary.setPrimaryImage(false);

        VehicleImage img1Primary = new VehicleImage();
        img1Primary.setUserVehicle(ownVehicle);
        img1Primary.setImageUrl("https://seed.invalid/101-primary.jpg");
        img1Primary.setPrimaryImage(true);

        VehicleImage img2 = new VehicleImage();
        img2.setUserVehicle(otherVehicle);
        img2.setImageUrl("https://seed.invalid/102-only.jpg");
        img2.setPrimaryImage(false);

        Pageable req = PageRequest.of(0, 20);
        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(viewer));
        when(userVehicleRepository.findFeedVehiclesWithImages(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ownVehicle, otherVehicle), req, 1610));
        when(vehicleImageRepository.findByUserVehicleIdIn(List.of(101L, 102L)))
                .thenReturn(List.of(img1Secondary, img1Primary, img2));

        Page<VehicleCardDTO> result = userVehicleService.getFeedVehicles("user@test.com", req);

        assertEquals(2, result.getContent().size());
        assertEquals(1610, result.getTotalElements());
        assertEquals("https://seed.invalid/101-primary.jpg", result.getContent().get(0).getImageUrl());
        assertEquals(Boolean.TRUE, result.getContent().get(0).getOwnedByCurrentUser());
        assertEquals("https://seed.invalid/102-only.jpg", result.getContent().get(1).getImageUrl());
        assertEquals(Boolean.FALSE, result.getContent().get(1).getOwnedByCurrentUser());
        verify(vehicleImageRepository, times(1)).findByUserVehicleIdIn(List.of(101L, 102L));
    }
}
