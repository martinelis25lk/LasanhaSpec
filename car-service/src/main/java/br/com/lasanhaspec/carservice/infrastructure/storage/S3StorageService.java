package br.com.lasanhaspec.carservice.infrastructure.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;

@Service
@Profile("!local & !perf")
public class S3StorageService implements StorageService {

    private final S3Client s3Client;
    private final String bucketName;
    private static final Logger log = LoggerFactory.getLogger(S3StorageService.class);

    public S3StorageService(
            @Value("${spring.aws.s3.bucket-name:${aws.s3.bucket-name}}") String bucketName,
            @Value("${spring.aws.region:${aws.region.static}}") String region
    ) {
        this.bucketName = bucketName;
        this.s3Client = S3Client.builder()
                .region(Region.of(region))
                .build();
    }

    @Override
    public UploadResult uploadFile(MultipartFile file) {
        String originalName = file.getOriginalFilename() != null
                ? file.getOriginalFilename().replace(" ", "_")
                : "file";
        String fileName = UUID.randomUUID() + "-" + originalName;

        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName)
                            .key(fileName)
                            .contentType(file.getContentType())
                            .build(),
                    RequestBody.fromBytes(file.getBytes())
            );
        } catch (IOException e) {
            log.error("Failed to read file bytes for S3 upload: {}", e.getMessage(), e);
            throw new UncheckedIOException("Failed to upload file to S3", e);
        }

        String url = "https://" + bucketName + ".s3.amazonaws.com/" + fileName;
        return new UploadResult(url, fileName);
    }

    @Override
    public void deleteFile(String fileKey) {
        s3Client.deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(bucketName)
                        .key(fileKey)
                        .build()
        );
    }
}
