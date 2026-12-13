package satark;

import io.minio.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

interface BlobStore {
    void put(String key, byte[] body, String type);
    void remove(String key);
}

@Component
class Storage implements BlobStore {
    private final MinioClient s3;
    private final String bucket;
    private boolean ready;

    Storage(@Value("${S3_ENDPOINT}") String endpoint, @Value("${S3_BUCKET}") String bucket,
            @Value("${S3_ACCESS_KEY}") String access, @Value("${S3_SECRET_KEY}") String secret) {
        this.bucket = bucket;
        s3 = MinioClient.builder().endpoint(endpoint).credentials(access, secret).build();
    }
    private synchronized void ensureBucket() throws Exception {
        if (ready) return;
        if (!s3.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()))
            s3.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        ready = true;
    }
    public void put(String key, byte[] body, String type) {
        try {
            ensureBucket();
            s3.putObject(PutObjectArgs.builder().bucket(bucket).object(key).contentType(type)
                .data(body, body.length).build());
        } catch (Exception e) { throw new IllegalStateException("Storage unavailable"); }
    }
    public void remove(String key) {
        try { s3.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build()); }
        catch (Exception e) { throw new IllegalStateException("Storage cleanup failed"); }
    }
}
