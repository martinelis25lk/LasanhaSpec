package br.com.lasanhaspec.carservice.infrastructure.storage;

public class UploadResult {

    private final String url;
    private final String key;

    public UploadResult(String url, String key) {
        this.url = url;
        this.key = key;
    }

    public String getUrl() {
        return url;
    }

    public String getKey() {
        return key;
    }
}
