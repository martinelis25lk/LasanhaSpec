package br.com.lasanhaspec.carservice.service;


import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.domain.models.UserVehicle;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import br.com.lasanhaspec.carservice.domain.models.VehicleImage;
import br.com.lasanhaspec.carservice.dto.CreateUserVehicleDTO;
import br.com.lasanhaspec.carservice.dto.VehicleCardDTO;
import br.com.lasanhaspec.carservice.dto.VehicleImageDTO;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.infrastructure.storage.StorageService;
import br.com.lasanhaspec.carservice.infrastructure.storage.UploadResult;
import br.com.lasanhaspec.carservice.mappers.VehicleCardMapper;
import br.com.lasanhaspec.carservice.repository.UserRepository;
import br.com.lasanhaspec.carservice.repository.UserVehicleRepository;
import br.com.lasanhaspec.carservice.repository.VehicleCatalogRepository;
import br.com.lasanhaspec.carservice.repository.VehicleImageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class UserVehicleService {


    private final UserVehicleRepository userVehicleRepository;
    private final VehicleImageRepository vehicleImageRepository;
    private final StorageService storageService;
    private final VehicleCatalogRepository vehicleCatalogRepository;
    private final UserRepository userRepository;
    private static final Logger log = LoggerFactory.getLogger(UserVehicleService.class);

    private static final long MAX_SIZE = 5 * 1024 * 1024; // 5mb

    public UserVehicleService(
            UserVehicleRepository userVehicleRepository,
            StorageService storageService,
            VehicleCatalogRepository vehicleCatalogRepository,
            VehicleImageRepository vehicleImageRepository,
            UserRepository userRepository
            ){
        this.userVehicleRepository = userVehicleRepository;
        this.storageService = storageService;
        this.vehicleCatalogRepository = vehicleCatalogRepository;
        this.vehicleImageRepository = vehicleImageRepository;
        this.userRepository = userRepository;
    }



    public String uploadVehicleImage(Long vehicleId, MultipartFile file, String email) {

        UserVehicle vhc = getOwnedVehicle(vehicleId, email);

        UserVehicle vehicle = userVehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("vehicle not found UserVehicleService KKKKK"));

        long count = vehicleImageRepository.countByUserVehicleId(vehicleId);



        if (count >= 5) {
            throw new BusinessException("Only 5 images per vehicle");
        }

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Arquivo vazio");
        }

        if (file.getSize() > MAX_SIZE) {
            throw new IllegalArgumentException("Arquivo muito grande");
        }

        String contentType = file.getContentType();

        if (contentType == null || !contentType.startsWith("image/")) {
            throw new IllegalArgumentException("Apenas imagens são permitidas");
        }

        String filename = file.getOriginalFilename();

        if (filename == null ||
                !(filename.toLowerCase().endsWith(".jpg") ||
                        filename.endsWith(".jpeg") ||
                        filename.endsWith(".png") ||
                        filename.endsWith(".webp"))) {
            throw new IllegalArgumentException("Formato de imagem não suportado");
        }



        UploadResult result = storageService.uploadFile(file);

        VehicleImage image = new VehicleImage();
        image.setUserVehicle(vehicle);
        image.setImageUrl(result.getUrl());
        image.setS3Key(result.getKey());

       // boolean isFirstImage = vehicle.getImages().isEmpty();
       // image.setPrimaryImage(isFirstImage);

        boolean hasImages = vehicleImageRepository.existsByUserVehicleId(vehicleId);
        image.setPrimaryImage(!hasImages);

        vehicleImageRepository.save(image);
        System.out.println("SALVOU IMAGEM NO BANCO");

        return result.getUrl();
    }



    public VehicleCardDTO getVehicleByIdForAuthenticatedUser(Long vehicleId, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        UserVehicle vehicle = userVehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));

        boolean isOwner = Objects.equals(vehicle.getUserId(), user.getId());
        if (!isOwner && !Boolean.TRUE.equals(vehicle.getActive())) {
            throw new BusinessException("You do not have permission to access this vehicle");
        }

        VehicleCardDTO dto = VehicleCardMapper.toDTO(vehicle);
        dto.setOwnedByCurrentUser(isOwner);
        return dto;
    }


    public VehicleCardDTO updateVehicleFromAuthenticatedUser(
            Long vehicleId,
            CreateUserVehicleDTO dto,
            String email
    ) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        UserVehicle vehicle = userVehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));

        if (!vehicle.getUserId().equals(user.getId())) {
            throw new BusinessException("You do not have permission to update this vehicle");
        }

        VehicleCatalogModel model = vehicleCatalogRepository.findById(dto.getVehicleCatalogModelId())
                .orElseThrow(() -> new ResourceNotFoundException("Catalog vehicle not found"));

        vehicle.setVehicleCatalogModel(model);
        vehicle.setNickname(dto.getNickName());
        vehicle.setCurrentHorsePower(dto.getCurrentHorsePower());
        vehicle.setCurrentTorque(dto.getCurrentTorque());
        vehicle.setCurrentWeight(dto.getCurrentWeight());

        UserVehicle saved = userVehicleRepository.save(vehicle);

        return VehicleCardMapper.toDTO(saved);
    }



    public void deleteVehicleFromAuthenticatedUser(Long vehicleId, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        UserVehicle vehicle = userVehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));

        if (!vehicle.getUserId().equals(user.getId())) {
            throw new BusinessException("You do not have permission to delete this vehicle");
        }

        userVehicleRepository.delete(vehicle);
    }



    public Long createUserVehicle(CreateUserVehicleDTO dto, String email){

        User user = userRepository.findByEmail(email)
                .orElseThrow(()->
                        new ResourceNotFoundException("User not found"));

        VehicleCatalogModel model = vehicleCatalogRepository
                .findById(dto.getVehicleCatalogModelId())
                .orElseThrow(() ->
                        new ResourceNotFoundException("Catalog vehicle not found, create first a a vehicle in the catalog"));

        UserVehicle vehicle = new UserVehicle();
        vehicle.setUserId(user.getId());
        vehicle.setVehicleCatalogModel(model);
        vehicle.setNickname(dto.getNickName());
        vehicle.setCurrentHorsePower(dto.getCurrentHorsePower());
        vehicle.setCurrentWeight(dto.getCurrentWeight());
        vehicle.setCurrentTorque(dto.getCurrentTorque());
        vehicle.setActive(true);
        return userVehicleRepository.save(vehicle).getId();
    }





    public void deleteVehicleImage(Long vehicleId, Long imageId, String email){

        UserVehicle vehicle = getOwnedVehicle(vehicleId, email);

        VehicleImage image = vehicleImageRepository.findById(imageId)
                .orElseThrow(() -> new ResourceNotFoundException("Image not found"));

        if (!image.getUserVehicle().getId().equals(vehicle.getId())) {
            throw new BusinessException("Image does not belong to this vehicle");
        }


        if (image.getUserVehicle() == null ||
                !image.getUserVehicle().getId().equals(vehicleId)) {
            throw new BusinessException("Image does not belong to vehicle");
        }

        log.info("User {} added vehicle '{}' to garage",
                email,  vehicle.getNickname());

        storageService.deleteFile(image.getS3Key());
        vehicleImageRepository.delete(image);

    }


    public List<VehicleCardDTO> getUserVehicles(){
        return userVehicleRepository.findAll()
                .stream()
                .map(VehicleCardMapper::toDTO)
                .toList();
    }

    public List<VehicleImageDTO> getVehicleImages(Long vehicleId, String email) {
        getOwnedVehicle(vehicleId, email);

        return vehicleImageRepository.findByUserVehicleId(vehicleId).stream()
                .map(img -> new VehicleImageDTO(img.getId(), img.getImageUrl(), img.getPrimaryImage()))
                .toList();
    }


    @Transactional
    public void setPrimaryImage(Long vehicleId, Long imageId, String email) {

        UserVehicle vehicle = getOwnedVehicle(vehicleId, email);
        VehicleImage image = vehicleImageRepository.findById(imageId)
                .orElseThrow(() -> new ResourceNotFoundException("Image not found"));
        if (!image.getUserVehicle().getId().equals(vehicle.getId())) {
            throw new BusinessException("Image does not belong to this vehicle");
        }
        vehicle.getImages().forEach(img -> img.setPrimaryImage(false));

        image.setPrimaryImage(true);

        vehicleImageRepository.saveAll(vehicle.getImages());
        vehicleImageRepository.save(image);

    }



    public String getPrimaryImageUrl(Long vehicleId){
        VehicleImage image_url = new VehicleImage();



        return vehicleImageRepository
                .findByUserVehicleIdAndPrimaryImageTrue(vehicleId)
                .map(VehicleImage::getImageUrl)
                .orElse(null);

    }


    public List<VehicleCardDTO> getVehiclesFromAuthenticatedUser(String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));

        List<UserVehicle> vehicles =
                userVehicleRepository.findByUserId(user.getId());

        return vehicles.stream()
                .map(v -> {
                    VehicleCardDTO dto = VehicleCardMapper.toDTO(v);
                    dto.setOwnedByCurrentUser(true);
                    return dto;
                })
                .toList();
    }


    private UserVehicle getOwnedVehicle(Long vehicleId, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        UserVehicle vehicle = userVehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));

        if (!Objects.equals(vehicle.getUserId(), user.getId())) {
            throw new BusinessException("You do not have permission to access this vehicle");
        }

        return vehicle;
    }



    private static final int DEFAULT_FEED_PAGE_SIZE = 20;
    private static final int MAX_FEED_PAGE_SIZE = 100;

    public Page<VehicleCardDTO> getFeedVehicles(){
        return getFeedVehicles(null, defaultFeedPageable());
    }

    public Page<VehicleCardDTO> getFeedVehicles(String email){
        return getFeedVehicles(email, defaultFeedPageable());
    }

    @Transactional(readOnly = true)
    public Page<VehicleCardDTO> getFeedVehicles(String email, Pageable pageable){
        Pageable safePageable = sanitizeFeedPageable(pageable);

        Long currentUserId = email == null
                ? null
                : userRepository.findByEmail(email).map(User::getId).orElse(null);

        Page<UserVehicle> page = userVehicleRepository.findFeedVehiclesWithImages(safePageable);
        if (page.isEmpty()) {
            return Page.empty(safePageable);
        }

        List<Long> vehicleIds = page.getContent().stream()
                .map(UserVehicle::getId)
                .toList();

        Map<Long, List<VehicleImage>> imagesByVehicleId = vehicleImageRepository
                .findByUserVehicleIdIn(vehicleIds)
                .stream()
                .collect(Collectors.groupingBy(img -> img.getUserVehicle().getId()));

        List<VehicleCardDTO> content = page.getContent().stream()
                .map(v -> {
                    VehicleCardDTO dto = VehicleCardMapper.toDTO(
                            v,
                            imagesByVehicleId.getOrDefault(v.getId(), List.of())
                    );
                    dto.setOwnedByCurrentUser(currentUserId != null && Objects.equals(v.getUserId(), currentUserId));
                    return dto;
                })
                .toList();

        return new PageImpl<>(content, safePageable, page.getTotalElements());
    }

    private Pageable defaultFeedPageable() {
        return PageRequest.of(0, DEFAULT_FEED_PAGE_SIZE, Sort.by(Sort.Direction.DESC, "id"));
    }

    private Pageable sanitizeFeedPageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return defaultFeedPageable();
        }
        int pageNumber = Math.max(pageable.getPageNumber(), 0);
        int pageSize = Math.min(Math.max(pageable.getPageSize(), 1), MAX_FEED_PAGE_SIZE);
        Sort sort = pageable.getSort().isSorted()
                ? pageable.getSort()
                : Sort.by(Sort.Direction.DESC, "id");
        return PageRequest.of(pageNumber, pageSize, sort);
    }




}
