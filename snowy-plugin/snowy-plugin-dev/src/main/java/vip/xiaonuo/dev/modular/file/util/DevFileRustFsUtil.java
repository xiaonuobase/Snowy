/*
 * Copyright [2022] [https://www.xiaonuo.vip]
 *
 * Snowy采用APACHE LICENSE 2.0开源协议，您在使用过程中，需要注意以下几点：
 *
 * 1.请不要删除和修改根目录下的LICENSE文件。
 * 2.请不要删除和修改Snowy源码头部的版权声明。
 * 3.本项目代码可免费商业使用，商业使用请保留源码和相关描述文件的项目出处，作者声明等。
 * 4.分发源码时候，请注明软件出处 https://www.xiaonuo.vip
 * 5.不可二次分发开源参与同类竞品，如有想法可联系团队xiaonuobase@qq.com商议合作。
 * 6.若您的项目无法满足以上几点，需要更多功能代码，获取Snowy商业授权许可，请在官网购买授权，地址为 https://www.xiaonuo.vip
 */
package vip.xiaonuo.dev.modular.file.util;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.IORuntimeException;
import cn.hutool.core.io.IoUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import vip.xiaonuo.common.exception.CommonException;
import vip.xiaonuo.dev.api.DevConfigApi;
import vip.xiaonuo.dev.modular.file.enums.DevFileBucketAuthEnum;

import javax.activation.MimetypesFileTypeMap;
import java.io.*;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * RUSTFS文件工具类
 * RustFS完全兼容S3协议，使用AWS S3 SDK访问
 * 参考文档：<a href="https://rustfs.com">RustFS官网</a>
 *
 * @author xuyuxiang
 * @date 2025/12/5 12:30
 */
@Slf4j
public class DevFileRustFsUtil {

    /**
     * -- GETTER --
     *  获取操作的客户端
     *
     */
    @Getter
    private static volatile S3Client client;

    private static volatile String defaultBucketName;

    private static volatile String endpoint;

    /** 当前缓存客户端对应的连接配置（endpoint、accessKey、secretKey、region），任一变化时重建客户端 */
    private static List<String> clientConfig;

    private static final String SNOWY_FILE_RUSTFS_ACCESS_KEY_KEY = "SNOWY_FILE_RUSTFS_ACCESS_KEY";
    private static final String SNOWY_FILE_RUSTFS_SECRET_KEY_KEY = "SNOWY_FILE_RUSTFS_SECRET_KEY";
    private static final String SNOWY_FILE_RUSTFS_END_POINT_KEY = "SNOWY_FILE_RUSTFS_END_POINT";
    private static final String SNOWY_FILE_RUSTFS_DEFAULT_BUCKET_NAME = "SNOWY_FILE_RUSTFS_DEFAULT_BUCKET_NAME";
    private static final String SNOWY_FILE_RUSTFS_REGION_KEY = "SNOWY_FILE_RUSTFS_REGION";

    /** 服务端加密方式配置项：NONE不加密（默认）/SSE_S3/SSE_KMS，需RustFS服务端已配置主密钥或KMS，否则写入会被拒绝 */
    public static final String SSE_MODE_PROPERTY = "snowy.file.rustfs.sse-mode";

    /** SSE_KMS方式使用的KMS密钥ID配置项，为空时用服务端默认密钥 */
    public static final String SSE_KMS_KEY_ID_PROPERTY = "snowy.file.rustfs.sse-kms-key-id";

    /** 服务端加密方式：SSE-S3 */
    public static final String SSE_MODE_S3 = "SSE_S3";

    /** 服务端加密方式：SSE-KMS */
    public static final String SSE_MODE_KMS = "SSE_KMS";

    /**
     * 初始化操作的客户端：每次读取最新配置，配置未变时复用缓存客户端，变化时关闭旧客户端并重建
     *
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    private static void initClient() {

        DevConfigApi devConfigApi = SpringUtil.getBean(DevConfigApi.class);

        /* accessKey */
        String accessKey = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_ACCESS_KEY_KEY);

        if(ObjectUtil.isEmpty(accessKey)) {
            throw new CommonException("RUSTFS文件操作客户端未正确配置：accessKey为空");
        }

        /* secretKey */
        String secretKey = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_SECRET_KEY_KEY);

        if(ObjectUtil.isEmpty(secretKey)) {
            throw new CommonException("RUSTFS文件操作客户端未正确配置：secretKey为空");
        }

        /* endpoint */
        String endpointValue = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_END_POINT_KEY);

        if(ObjectUtil.isEmpty(endpointValue)) {
            throw new CommonException("RUSTFS文件操作客户端未正确配置：endpoint为空");
        }

        /* 默认BucketName */
        String defaultBucketNameValue = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_DEFAULT_BUCKET_NAME);

        if(ObjectUtil.isEmpty(defaultBucketNameValue)) {
            throw new CommonException("RUSTFS文件操作客户端未正确配置：defaultBucketName为空");
        }

        /* region */
        String region = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_REGION_KEY);
        if(ObjectUtil.isEmpty(region)) {
            region = "us-east-1";
        }

        List<String> newClientConfig = List.of(endpointValue, accessKey, secretKey, region);
        synchronized (DevFileRustFsUtil.class) {
            endpoint = endpointValue;
            defaultBucketName = defaultBucketNameValue;
            // 连接配置未变化时复用已有客户端，避免每次调用新建客户端造成连接池泄漏
            if (client != null && newClientConfig.equals(clientConfig)) {
                return;
            }
            S3Client oldClient = client;
            client = S3Client.builder()
                    .endpointOverride(URI.create(endpointValue))
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(accessKey, secretKey)))
                    .region(Region.of(region))
                    .forcePathStyle(true)
                    .build();
            clientConfig = newClientConfig;
            // 配置变化后关闭旧客户端，仅在管理员修改连接配置的瞬间可能影响正在进行的请求
            if (oldClient != null) {
                closeQuietly(oldClient);
            }
        }
    }

    /**
     * 关闭客户端，关闭异常只记日志
     *
     * @author yubaoshan
     * @date 2026/10/13 14:50
     */
    private static void closeQuietly(S3Client s3Client) {
        try {
            s3Client.close();
        } catch (Exception e) {
            log.warn("关闭RUSTFS旧客户端失败：{}", e.getMessage());
        }
    }

    /**
     * 获取默认存储桶名称
     *
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     **/
    public static String getDefaultBucketName() {
        initClient();
        return defaultBucketName;
    }

    /**
     * 销毁操作的客户端
     *
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void destroyClient() {
        synchronized (DevFileRustFsUtil.class) {
            if (ObjectUtil.isNotEmpty(client)) {
                closeQuietly(client);
            }
            // 销毁后清空缓存，下次调用按最新配置重建
            client = null;
            clientConfig = null;
        }
    }

    /**
     * 查询存储桶是否存在
     * 例如：传入参数examplebucket，返回true代表存在此桶
     *
     * @param bucketName 桶名称
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static boolean doesBucketExist(String bucketName) {
        try {
            initClient();
            HeadBucketRequest headBucketRequest = HeadBucketRequest.builder().bucket(bucketName).build();
            client.headBucket(headBucketRequest);
            return true;
        } catch (NoSuchBucketException e) {
            return false;
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 创建存储桶
     *
     * @param bucketName 桶名称
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void createBucket(String bucketName) {
        try {
            initClient();
            CreateBucketRequest createBucketRequest = CreateBucketRequest.builder().bucket(bucketName).build();
            client.createBucket(createBucketRequest);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 设置预定义策略
     * 预定义策略如公有读、公有读写、私有读
     *
     * @param bucketName 桶名称
     * @param devFileBucketAuthEnum 存储桶权限
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void setBucketAcl(String bucketName, DevFileBucketAuthEnum devFileBucketAuthEnum) {
        setFileAcl(bucketName, "*", devFileBucketAuthEnum);
    }

    /**
     * 判断是否存在文件
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static boolean isExistingFile(String bucketName, String key) {
        try {
            initClient();
            HeadObjectRequest headObjectRequest = HeadObjectRequest.builder().bucket(bucketName).key(key).build();
            client.headObject(headObjectRequest);
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 获取对象实际大小（字节），对象不存在返回null，连接或鉴权异常直接报错
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    public static Long getFileSize(String bucketName, String key) {
        try {
            initClient();
            HeadObjectRequest headObjectRequest = HeadObjectRequest.builder().bucket(bucketName).key(key).build();
            return client.headObject(headObjectRequest).contentLength();
        } catch (S3Exception e) {
            // 对象不存在时部分兼容实现只返回404状态码，不一定映射为NoSuchKeyException
            if (e instanceof NoSuchKeyException || e.statusCode() == 404) {
                return null;
            }
            throw new CommonException("读取RUSTFS对象信息失败：{}", e.getMessage());
        } catch (CommonException e) {
            throw e;
        } catch (Exception e) {
            throw new CommonException("读取RUSTFS对象信息失败：{}", e.getMessage());
        }
    }

    /**
     * 按已知长度流式存储文件，不整读进内存，不返回地址，结束后关闭文件流
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    public static void storageFile(String bucketName, String key, InputStream inputStream, long size) {
        try {
            initClient();
            // 确保bucket存在
            if (!doesBucketExist(bucketName)) {
                createBucket(bucketName);
            }
            PutObjectRequest putObjectRequest = applySse(PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType(getFileContentType(key)))
                    .build();
            client.putObject(putObjectRequest, RequestBody.fromInputStream(inputStream, size));
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        } finally {
            IoUtil.close(inputStream);
        }
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param file      文件
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void storageFile(String bucketName, String key, File file) {
        BufferedInputStream inputStream;
        try {
            inputStream = FileUtil.getInputStream(file);
        } catch (IORuntimeException e) {
            throw new CommonException("获取文件流异常，名称是：{}", file.getName());
        }
        storageFile(bucketName, key, inputStream);
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param multipartFile      文件
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void storageFile(String bucketName, String key, MultipartFile multipartFile) {
        InputStream inputStream;
        try {
            inputStream = multipartFile.getInputStream();
        } catch (IOException e) {
            throw new CommonException("获取文件流异常，名称是：{}", multipartFile.getName());
        }
        storageFile(bucketName, key, inputStream);
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param bytes      文件字节数组
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void storageFile(String bucketName, String key, byte[] bytes) {
        try {
            initClient();
            // 确保bucket存在
            if (!doesBucketExist(bucketName)) {
                createBucket(bucketName);
            }
            PutObjectRequest putObjectRequest = applySse(PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType(getFileContentType(key)))
                    .build();
            client.putObject(putObjectRequest, RequestBody.fromBytes(bytes));
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName  桶名称
     * @param key         唯一标示id，例如a.txt, doc/a.txt
     * @param inputStream 文件流
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void storageFile(String bucketName, String key, InputStream inputStream) {
        try {
            initClient();
            // 确保bucket存在
            if (!doesBucketExist(bucketName)) {
                createBucket(bucketName);
            }
            byte[] bytes = IoUtil.readBytes(inputStream);
            PutObjectRequest putObjectRequest = applySse(PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType(getFileContentType(key)))
                    .build();
            client.putObject(putObjectRequest, RequestBody.fromBytes(bytes));
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        } finally {
            IoUtil.close(inputStream);
        }
    }

    /**
     * 存储文件，返回外网地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param file      文件
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static String storageFileWithReturnUrl(String bucketName, String key, File file) {
        storageFile(bucketName, key, file);
        setFileAcl(bucketName, key, DevFileBucketAuthEnum.PUBLIC_READ);
        return getFileAuthUrl(bucketName, key);
    }

    /**
     * 存储文件，返回外网地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param multipartFile      文件
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static String storageFileWithReturnUrl(String bucketName, String key, MultipartFile multipartFile) {
        storageFile(bucketName, key, multipartFile);
        setFileAcl(bucketName, key, DevFileBucketAuthEnum.PUBLIC_READ);
        return getFileAuthUrl(bucketName, key);
    }

    /**
     * 存储文件，返回外网地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param bytes      文件字节数组
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static String storageFileWithReturnUrl(String bucketName, String key, byte[] bytes) {
        storageFile(bucketName, key, bytes);
        setFileAcl(bucketName, key, DevFileBucketAuthEnum.PUBLIC_READ);
        return getFileAuthUrl(bucketName, key);
    }

    /**
     * 存储文件，返回外网地址
     *
     * @param bucketName  桶名称
     * @param key         唯一标示id，例如a.txt, doc/a.txt
     * @param inputStream 文件流
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static String storageFileWithReturnUrl(String bucketName, String key, InputStream inputStream) {
        storageFile(bucketName, key, inputStream);
        setFileAcl(bucketName, key, DevFileBucketAuthEnum.PUBLIC_READ);
        return getFileAuthUrl(bucketName, key);
    }

    /**
     * 获取某个bucket下的文件字节
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static byte[] getFileBytes(String bucketName, String key) {
        try {
            initClient();
            GetObjectRequest getObjectRequest = GetObjectRequest.builder().bucket(bucketName).key(key).build();
            InputStream inputStream = client.getObject(getObjectRequest);
            return IoUtil.readBytes(inputStream);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 按范围读取对象开头最多maxBytes个字节，不整读对象，对象不存在时报错
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    public static byte[] readFileHead(String bucketName, String key, int maxBytes) {
        ResponseInputStream<GetObjectResponse> inputStream = null;
        try {
            initClient();
            GetObjectRequest getObjectRequest = GetObjectRequest.builder().bucket(bucketName).key(key)
                    .range("bytes=0-" + (Math.max(1, maxBytes) - 1)).build();
            inputStream = client.getObject(getObjectRequest);
            // 服务端不支持范围读取时可能返回整个对象，这里只读到上限为止，读完上限后直接断开
            byte[] head = readAtMost(inputStream, maxBytes);
            inputStream.abort();
            return head;
        } catch (Exception e) {
            if (ObjectUtil.isNotNull(inputStream)) {
                inputStream.abort();
            }
            if (e instanceof CommonException) {
                throw (CommonException) e;
            }
            throw new CommonException("读取RUSTFS文件头失败：{}", e.getMessage());
        } finally {
            IoUtil.close(inputStream);
        }
    }

    /**
     * 从输入流读取最多maxBytes个字节，不足时返回实际读到的字节
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    public static byte[] readAtMost(InputStream inputStream, int maxBytes) throws IOException {
        byte[] buffer = new byte[Math.max(0, maxBytes)];
        int total = 0;
        while (total < buffer.length) {
            int read = inputStream.read(buffer, total, buffer.length - total);
            if (read < 0) {
                break;
            }
            total += read;
        }
        return total == buffer.length ? buffer : Arrays.copyOf(buffer, total);
    }

    /**
     * 把对象边读边写入输出流，不整读进内存，结束后关闭对象流，不关闭输出流
     *
     * @param bucketName   桶名称
     * @param key          唯一标示id，例如a.txt, doc/a.txt
     * @param outputStream 输出流
     * @author yubaoshan
     * @date 2026/10/13 23:50
     */
    public static void writeFileToStream(String bucketName, String key, OutputStream outputStream) {
        ResponseInputStream<GetObjectResponse> inputStream = null;
        try {
            initClient();
            GetObjectRequest getObjectRequest = GetObjectRequest.builder().bucket(bucketName).key(key).build();
            inputStream = client.getObject(getObjectRequest);
            IoUtil.copy(inputStream, outputStream);
        } catch (Exception e) {
            // 中途失败（如客户端断开）时直接断开连接，否则关闭对象流会把剩余内容全部读完
            if (ObjectUtil.isNotNull(inputStream)) {
                inputStream.abort();
            }
            if (e instanceof CommonException) {
                throw (CommonException) e;
            }
            throw new CommonException("读取RUSTFS文件失败：{}", e.getMessage());
        } finally {
            IoUtil.close(inputStream);
        }
    }

    /**
     * 设置文件访问权限管理
     *
     * @param bucketName     桶名称
     * @param key             唯一标示id，例如a.txt, doc/a.txt
     * @param devFileBucketAuthEnum 文件权限
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void setFileAcl(String bucketName, String key, DevFileBucketAuthEnum devFileBucketAuthEnum) {
        try {
            initClient();
            String policy;
            if (devFileBucketAuthEnum.equals(DevFileBucketAuthEnum.PUBLIC_READ)) {
                policy = "public-read";
            } else if (devFileBucketAuthEnum.equals(DevFileBucketAuthEnum.PUBLIC_READ_WRITE)) {
                policy = "public-read-write";
            } else {
                policy = "private";
            }
            // 使用bucket policy设置权限
            String policyJson = "{" +
                    "\"Version\":\"2012-10-17\"," +
                    "\"Statement\":[{" +
                    "\"Effect\":\"Allow\"," +
                    "\"Principal\":\"*\"," +
                    "\"Action\":[\"s3:GetObject\"]," +
                    "\"Resource\":\"arn:aws:s3:::" + bucketName + "/" + key + "*\"" +
                    "}]}";

            PutBucketPolicyRequest putBucketPolicyRequest = PutBucketPolicyRequest.builder()
                    .bucket(bucketName)
                    .policy(policyJson)
                    .build();
            client.putBucketPolicy(putBucketPolicyRequest);
        } catch (Exception e) {
            log.warn("设置文件ACL失败，可能不影响正常使用：{}", e.getMessage());
        }
    }

    /**
     * 拷贝文件
     *
     * @param originBucketName 源文件桶
     * @param originFileKey    源文件名称
     * @param newBucketName    新文件桶
     * @param newFileKey       新文件名称
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void copyFile(String originBucketName, String originFileKey, String newBucketName, String newFileKey) {
        try {
            initClient();
            CopyObjectRequest.Builder copyBuilder = CopyObjectRequest.builder()
                    .sourceBucket(originBucketName)
                    .sourceKey(originFileKey)
                    .destinationBucket(newBucketName)
                    .destinationKey(newFileKey);
            // 复制出的新对象同样按配置加密
            String sseMode = getSseMode();
            if (SSE_MODE_S3.equals(sseMode)) {
                copyBuilder.serverSideEncryption(ServerSideEncryption.AES256);
            } else if (SSE_MODE_KMS.equals(sseMode)) {
                copyBuilder.serverSideEncryption(ServerSideEncryption.AWS_KMS);
                String kmsKeyId = getSseKmsKeyId();
                if (ObjectUtil.isNotEmpty(kmsKeyId)) {
                    copyBuilder.ssekmsKeyId(kmsKeyId);
                }
            }
            CopyObjectRequest copyObjectRequest = copyBuilder.build();
            client.copyObject(copyObjectRequest);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 获取文件的下载地址（带鉴权和有效时间的），生成外网地址
     *
     * @param bucketName 文件桶
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param timeoutMillis 时效
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static String getFileAuthUrl(String bucketName, String key, Long timeoutMillis) {
        try {
            initClient();
            GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();
        
            // 使用client的配置信息创建预签名
            DevConfigApi devConfigApi = SpringUtil.getBean(DevConfigApi.class);
            String accessKey = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_ACCESS_KEY_KEY);
            String secretKey = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_SECRET_KEY_KEY);
            String regionStr = devConfigApi.getValueByKey(SNOWY_FILE_RUSTFS_REGION_KEY);
            if(ObjectUtil.isEmpty(regionStr)) {
                regionStr = "us-east-1";
            }
            
            S3Presigner presigner = S3Presigner.builder()
                            .credentialsProvider(StaticCredentialsProvider.create(
                                    AwsBasicCredentials.create(accessKey, secretKey)))
                            .region(Region.of(regionStr))
                            .endpointOverride(URI.create(endpoint))
                            .build();

            GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                            .signatureDuration(Duration.ofMillis(timeoutMillis))
                            .getObjectRequest(getObjectRequest)
                            .build();

            String url = presigner.presignGetObject(presignRequest).url().toString();
            presigner.close();
            return url;
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 获取文件的下载地址（永久的，文件必须为公有读），生成外网地址
     *
     * @param bucketName 文件桶
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static String getFileAuthUrl(String bucketName, String key) {
        try {
            initClient();
            return endpoint + "/" + bucketName + "/" + key;
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 删除文件
     *
     * @param bucketName 文件桶
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     */
    public static void deleteFile(String bucketName, String key) {
        try {
            initClient();
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();
            client.deleteObject(deleteObjectRequest);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 按前缀批量删除对象，返回删除的对象数；前缀不能为空，避免误删整个桶
     *
     * @author yubaoshan
     * @date 2026/12/02 21:00
     */
    public static int deleteByPrefix(String bucketName, String prefix) {
        if (StrUtil.isBlank(prefix) || StrUtil.isBlank(prefix.replace("/", ""))) {
            throw new CommonException("按前缀删除RUSTFS对象时前缀不能为空");
        }
        initClient();
        int count = 0;
        try {
            String token = null;
            do {
                ListObjectsV2Response response = client.listObjectsV2(ListObjectsV2Request.builder()
                        .bucket(bucketName).prefix(prefix).continuationToken(token).maxKeys(1000).build());
                List<ObjectIdentifier> idList = response.contents().stream()
                        .map(item -> ObjectIdentifier.builder().key(item.key()).build()).toList();
                if (!idList.isEmpty()) {
                    client.deleteObjects(DeleteObjectsRequest.builder().bucket(bucketName)
                            .delete(Delete.builder().objects(idList).quiet(true).build()).build());
                    count += idList.size();
                }
                token = Boolean.TRUE.equals(response.isTruncated()) ? response.nextContinuationToken() : null;
            } while (token != null);
            return count;
        } catch (Exception e) {
            throw new CommonException("按前缀删除RUSTFS对象失败：{}", e.getMessage());
        }
    }

    /**
     * 读取服务端加密方式配置，未配置或不认识时按不加密处理
     *
     * @author yubaoshan
     * @date 2026/10/25 10:00
     */
    public static String getSseMode() {
        String sseMode;
        try {
            sseMode = SpringUtil.getProperty(SSE_MODE_PROPERTY, "NONE");
        } catch (Exception e) {
            return "NONE";
        }
        String normalized = ObjectUtil.isEmpty(sseMode) ? "NONE" : sseMode.trim().toUpperCase();
        return SSE_MODE_S3.equals(normalized) || SSE_MODE_KMS.equals(normalized) ? normalized : "NONE";
    }

    /**
     * 读取SSE_KMS方式的KMS密钥ID，未配置返回null
     *
     * @author yubaoshan
     * @date 2026/10/25 10:00
     */
    public static String getSseKmsKeyId() {
        try {
            String keyId = SpringUtil.getProperty(SSE_KMS_KEY_ID_PROPERTY, "");
            return ObjectUtil.isEmpty(keyId) ? null : keyId.trim();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 按配置给上传请求加上服务端加密请求头，不加密时原样返回
     *
     * @author yubaoshan
     * @date 2026/10/25 10:00
     */
    private static PutObjectRequest.Builder applySse(PutObjectRequest.Builder builder) {
        String sseMode = getSseMode();
        if (SSE_MODE_S3.equals(sseMode)) {
            builder.serverSideEncryption(ServerSideEncryption.AES256);
        } else if (SSE_MODE_KMS.equals(sseMode)) {
            builder.serverSideEncryption(ServerSideEncryption.AWS_KMS);
            String kmsKeyId = getSseKmsKeyId();
            if (ObjectUtil.isNotEmpty(kmsKeyId)) {
                builder.ssekmsKeyId(kmsKeyId);
            }
        }
        return builder;
    }

    /**
     * 发起原生分片上传，按配置带上服务端加密请求头，返回分片上传ID
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    public static String createMultipartUpload(String bucketName, String key) {
        try {
            initClient();
            if (!doesBucketExist(bucketName)) {
                createBucket(bucketName);
            }
            CreateMultipartUploadRequest.Builder builder = CreateMultipartUploadRequest.builder()
                    .bucket(bucketName).key(key).contentType(getFileContentType(key));
            String sseMode = getSseMode();
            if (SSE_MODE_S3.equals(sseMode)) {
                builder.serverSideEncryption(ServerSideEncryption.AES256);
            } else if (SSE_MODE_KMS.equals(sseMode)) {
                builder.serverSideEncryption(ServerSideEncryption.AWS_KMS);
                String kmsKeyId = getSseKmsKeyId();
                if (ObjectUtil.isNotEmpty(kmsKeyId)) {
                    builder.ssekmsKeyId(kmsKeyId);
                }
            }
            return client.createMultipartUpload(builder.build()).uploadId();
        } catch (CommonException e) {
            throw e;
        } catch (Exception e) {
            throw new CommonException("发起RUSTFS分片上传失败：{}", e.getMessage());
        }
    }

    /**
     * 按已知长度上传一个分片，不整读进内存，返回分片ETag，不关闭输入流
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    public static String uploadPart(String bucketName, String key, String uploadId, int partNumber, InputStream inputStream, long size) {
        try {
            initClient();
            UploadPartRequest uploadPartRequest = UploadPartRequest.builder().bucket(bucketName).key(key)
                    .uploadId(uploadId).partNumber(partNumber).contentLength(size).build();
            return client.uploadPart(uploadPartRequest, RequestBody.fromInputStream(inputStream, size)).eTag();
        } catch (Exception e) {
            throw new CommonException("上传RUSTFS分片失败：{}", e.getMessage());
        }
    }

    /**
     * 列出服务端已收到的分片，按分片号升序，上传ID不存在时报错
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    public static List<Part> listParts(String bucketName, String key, String uploadId) {
        try {
            initClient();
            List<Part> partList = new ArrayList<>();
            Integer marker = null;
            while (true) {
                ListPartsRequest.Builder builder = ListPartsRequest.builder().bucket(bucketName).key(key).uploadId(uploadId).maxParts(1000);
                if (marker != null) {
                    builder.partNumberMarker(marker);
                }
                ListPartsResponse response = client.listParts(builder.build());
                partList.addAll(response.parts());
                if (!Boolean.TRUE.equals(response.isTruncated()) || response.nextPartNumberMarker() == null) {
                    break;
                }
                marker = response.nextPartNumberMarker();
            }
            partList.sort(Comparator.comparing(Part::partNumber));
            return partList;
        } catch (Exception e) {
            throw new CommonException("查询RUSTFS已传分片失败：{}", e.getMessage());
        }
    }

    /**
     * 按服务端已收到的分片合并对象，分片不全时报错
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    public static void completeMultipartUpload(String bucketName, String key, String uploadId, int partTotal) {
        List<Part> partList = listParts(bucketName, key, uploadId);
        List<CompletedPart> completedPartList = new ArrayList<>();
        for (int partNumber = 1; partNumber <= partTotal; partNumber++) {
            int expected = partNumber;
            Part part = partList.stream().filter(item -> item.partNumber() == expected).findFirst()
                    .orElseThrow(() -> new CommonException("第{}个分片尚未上传，不能合并", expected));
            completedPartList.add(CompletedPart.builder().partNumber(part.partNumber()).eTag(part.eTag()).build());
        }
        try {
            client.completeMultipartUpload(CompleteMultipartUploadRequest.builder().bucket(bucketName).key(key).uploadId(uploadId)
                    .multipartUpload(CompletedMultipartUpload.builder().parts(completedPartList).build()).build());
        } catch (Exception e) {
            throw new CommonException("合并RUSTFS分片失败：{}", e.getMessage());
        }
    }

    /**
     * 中止分片上传并丢弃已传分片，上传ID已不存在时忽略
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    public static void abortMultipartUpload(String bucketName, String key, String uploadId) {
        try {
            initClient();
            client.abortMultipartUpload(AbortMultipartUploadRequest.builder().bucket(bucketName).key(key).uploadId(uploadId).build());
        } catch (S3Exception e) {
            if (e instanceof NoSuchUploadException || e.statusCode() == 404) {
                return;
            }
            throw new CommonException("中止RUSTFS分片上传失败：{}", e.getMessage());
        } catch (CommonException e) {
            throw e;
        } catch (Exception e) {
            throw new CommonException("中止RUSTFS分片上传失败：{}", e.getMessage());
        }
    }

    /**
     * 查询存储桶的对象锁与版本控制，返回bucket、versioning（ENABLED/SUSPENDED/OFF）、lockEnabled及默认保留规则，连不上存储时报错
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static JSONObject getBucketObjectLock(String bucketName) {
        initClient();
        String bucket = ObjectUtil.isEmpty(bucketName) ? defaultBucketName : bucketName;
        JSONObject result = JSONUtil.createObj().set("bucket", bucket).set("versioning", getBucketVersioning(bucket));
        try {
            ObjectLockConfiguration config = client.getObjectLockConfiguration(GetObjectLockConfigurationRequest.builder()
                    .bucket(bucket).build()).objectLockConfiguration();
            boolean enabled = config != null && ObjectLockEnabled.ENABLED.equals(config.objectLockEnabled());
            result.set("lockEnabled", enabled);
            DefaultRetention defaultRetention = enabled && config.rule() != null ? config.rule().defaultRetention() : null;
            if (defaultRetention != null) {
                result.set("defaultMode", defaultRetention.modeAsString()).set("defaultDays", defaultRetention.days())
                        .set("defaultYears", defaultRetention.years());
            }
        } catch (S3Exception e) {
            // 桶未开启对象锁时服务端返回ObjectLockConfigurationNotFoundError，不支持该接口的兼容实现同样按未开启处理
            result.set("lockEnabled", false).set("lockError", e.awsErrorDetails() == null ? e.getMessage() : e.awsErrorDetails().errorCode());
        } catch (Exception e) {
            throw new CommonException("查询RUSTFS桶对象锁配置失败：{}", e.getMessage());
        }
        return result;
    }

    /**
     * 查询存储桶版本控制状态：ENABLED、SUSPENDED，从未开启为OFF
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    private static String getBucketVersioning(String bucketName) {
        try {
            BucketVersioningStatus status = client.getBucketVersioning(GetBucketVersioningRequest.builder().bucket(bucketName).build()).status();
            return status == null || status == BucketVersioningStatus.UNKNOWN_TO_SDK_VERSION ? "OFF" : status.toString().toUpperCase();
        } catch (Exception e) {
            throw new CommonException("查询RUSTFS桶版本控制失败：{}", e.getMessage());
        }
    }

    /**
     * 列出与键完全相同的全部版本与删除标记，删除标记的versionId前加“#”区分
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static List<String> listKeyVersions(String bucketName, String key) {
        initClient();
        List<String> versionList = new ArrayList<>();
        try {
            String keyMarker = null;
            String versionIdMarker = null;
            while (true) {
                ListObjectVersionsResponse response = client.listObjectVersions(ListObjectVersionsRequest.builder().bucket(bucketName)
                        .prefix(key).keyMarker(keyMarker).versionIdMarker(versionIdMarker).maxKeys(1000).build());
                response.versions().stream().filter(item -> key.equals(item.key())).forEach(item -> versionList.add(item.versionId()));
                response.deleteMarkers().stream().filter(item -> key.equals(item.key())).forEach(item -> versionList.add("#" + item.versionId()));
                // 同前缀的键按字典序排在本键之后，下一页起点已不是本键时说明本键的版本已取完
                if (!Boolean.TRUE.equals(response.isTruncated()) || !key.equals(response.nextKeyMarker())) {
                    break;
                }
                keyMarker = response.nextKeyMarker();
                versionIdMarker = response.nextVersionIdMarker();
            }
            return versionList;
        } catch (Exception e) {
            throw new CommonException("列出RUSTFS对象版本失败：{}", e.getMessage());
        }
    }

    /**
     * 给对象全部版本设置或解除法律保留，桶须已开启对象锁，返回处理的版本数，对象不存在返回0
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static int setLegalHold(String bucketName, String key, boolean on) {
        int count = 0;
        for (String versionId : listKeyVersions(bucketName, key)) {
            if (versionId.startsWith("#")) {
                continue;
            }
            try {
                client.putObjectLegalHold(PutObjectLegalHoldRequest.builder().bucket(bucketName).key(key).versionId(versionId)
                        .legalHold(ObjectLockLegalHold.builder().status(on ? ObjectLockLegalHoldStatus.ON : ObjectLockLegalHoldStatus.OFF).build())
                        .build());
            } catch (Exception e) {
                throw new CommonException("{}RUSTFS对象法律保留失败（版本{}）：{}", on ? "设置" : "解除", versionId, e.getMessage());
            }
            count++;
        }
        return count;
    }

    /**
     * 查询对象某个版本是否处于法律保留，没有设置过返回false
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static boolean isLegalHoldOn(String bucketName, String key, String versionId) {
        initClient();
        try {
            ObjectLockLegalHold legalHold = client.getObjectLegalHold(GetObjectLegalHoldRequest.builder().bucket(bucketName).key(key)
                    .versionId(versionId).build()).legalHold();
            return legalHold != null && ObjectLockLegalHoldStatus.ON.equals(legalHold.status());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw new CommonException("查询RUSTFS对象法律保留失败：{}", e.getMessage());
        }
    }

    /**
     * 查询对象某个版本的保留期，返回mode与retainUntil（毫秒），没有保留期返回null
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static JSONObject getRetention(String bucketName, String key, String versionId) {
        initClient();
        try {
            ObjectLockRetention retention = client.getObjectRetention(GetObjectRetentionRequest.builder().bucket(bucketName).key(key)
                    .versionId(versionId).build()).retention();
            if (retention == null || retention.retainUntilDate() == null) {
                return null;
            }
            return JSONUtil.createObj().set("mode", retention.modeAsString()).set("retainUntil", retention.retainUntilDate().toEpochMilli());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return null;
            }
            throw new CommonException("查询RUSTFS对象保留期失败：{}", e.getMessage());
        }
    }

    /**
     * 按GOVERNANCE模式把对象全部版本的保留期设为指定时间（为空则清除），带绕过请求头以便缩短，已一致或已过期的跳过，返回改动的版本数
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static int setGovernanceRetention(String bucketName, String key, Date retainUntil) {
        long now = System.currentTimeMillis();
        Instant target = retainUntil == null ? null : Instant.ofEpochSecond(retainUntil.getTime() / 1000);
        int count = 0;
        for (String versionId : listKeyVersions(bucketName, key)) {
            if (versionId.startsWith("#")) {
                continue;
            }
            JSONObject current = getRetention(bucketName, key, versionId);
            Long currentUntil = current == null ? null : current.getLong("retainUntil");
            boolean currentActive = currentUntil != null && currentUntil > now;
            if (currentActive && ObjectLockRetentionMode.COMPLIANCE.toString().equals(current.getStr("mode"))) {
                // COMPLIANCE保留期谁都改不了，原样保留
                log.warn("RUSTFS对象{}版本{}已是COMPLIANCE保留期，跳过", key, versionId);
                continue;
            }
            if (target == null ? !currentActive : (currentActive && currentUntil == target.toEpochMilli())) {
                continue;
            }
            ObjectLockRetention retention = target == null ? ObjectLockRetention.builder().build()
                    : ObjectLockRetention.builder().mode(ObjectLockRetentionMode.GOVERNANCE).retainUntilDate(target).build();
            try {
                client.putObjectRetention(PutObjectRetentionRequest.builder().bucket(bucketName).key(key).versionId(versionId)
                        .retention(retention).bypassGovernanceRetention(true).build());
            } catch (Exception e) {
                throw new CommonException("{}RUSTFS对象保留期失败（版本{}）：{}", target == null ? "清除" : "设置", versionId, e.getMessage());
            }
            count++;
        }
        return count;
    }

    /**
     * 彻底删除对象：开过版本控制的桶逐个删除全部版本与删除标记（法律保留中的先解除），删完核对无残留，返回删除的版本数
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    public static int deleteAllVersions(String bucketName, String key, boolean bypassGovernance) {
        initClient();
        if ("OFF".equals(getBucketVersioning(bucketName))) {
            // 没开过版本控制的桶只有一个版本，普通删除即彻底删除
            boolean exists = isExistingFile(bucketName, key);
            deleteFile(bucketName, key);
            return exists ? 1 : 0;
        }
        int count = 0;
        for (String version : listKeyVersions(bucketName, key)) {
            String versionId = StrUtil.removePrefix(version, "#");
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder().bucket(bucketName).key(key).versionId(versionId)
                    .bypassGovernanceRetention(bypassGovernance ? Boolean.TRUE : null).build();
            try {
                client.deleteObject(deleteObjectRequest);
            } catch (S3Exception e) {
                // 被拒时看是否法律保留，是则解除后重删；保留期内（未带绕过或COMPLIANCE）的照实报错
                if (e.statusCode() != 403 || version.startsWith("#") || !isLegalHoldOn(bucketName, key, versionId)) {
                    throw new CommonException("删除RUSTFS对象版本{}失败：{}", versionId, e.getMessage());
                }
                try {
                    client.putObjectLegalHold(PutObjectLegalHoldRequest.builder().bucket(bucketName).key(key).versionId(versionId)
                            .legalHold(ObjectLockLegalHold.builder().status(ObjectLockLegalHoldStatus.OFF).build()).build());
                    client.deleteObject(deleteObjectRequest);
                } catch (Exception retryError) {
                    // 仍删不掉（如还在保留期内）时把法律保留加回去，不留下被削弱的对象
                    restoreLegalHold(bucketName, key, versionId);
                    throw new CommonException("解除法律保留后删除RUSTFS对象版本{}失败：{}", versionId, retryError.getMessage());
                }
            }
            count++;
        }
        int remain = listKeyVersions(bucketName, key).size();
        if (remain > 0) {
            throw new CommonException("RUSTFS对象{}仍有{}个版本未删除", key, remain);
        }
        return count;
    }

    /**
     * 把对象某个版本的法律保留加回去，失败只记日志
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    private static void restoreLegalHold(String bucketName, String key, String versionId) {
        try {
            client.putObjectLegalHold(PutObjectLegalHoldRequest.builder().bucket(bucketName).key(key).versionId(versionId)
                    .legalHold(ObjectLockLegalHold.builder().status(ObjectLockLegalHoldStatus.ON).build()).build());
        } catch (Exception e) {
            log.warn("恢复RUSTFS对象{}版本{}的法律保留失败：{}", key, versionId, e.getMessage());
        }
    }

    /**
     * 查询对象的服务端加密算法（如AES256、aws:kms），对象未加密返回null，对象不存在或查询失败同样返回null
     *
     * @author yubaoshan
     * @date 2026/10/25 10:00
     */
    public static String getServerSideEncryption(String bucketName, String key) {
        try {
            initClient();
            HeadObjectResponse response = client.headObject(HeadObjectRequest.builder().bucket(bucketName).key(key).build());
            String algorithm = response.serverSideEncryptionAsString();
            return ObjectUtil.isEmpty(algorithm) ? null : algorithm;
        } catch (Exception e) {
            log.warn("查询RUSTFS对象加密状态失败，对象：{}，原因：{}", key, e.getMessage());
            return null;
        }
    }

    /**
     * 根据文件名获取ContentType
     *
     * @author xuyuxiang
     * @date 2025/12/5 12:30
     **/
    private static String getFileContentType(String key) {
        // 根据文件名获取contentType
        String contentType = "application/octet-stream";
        if (key.contains(".")) {
            contentType = MimetypesFileTypeMap.getDefaultFileTypeMap().getContentType(key);
        }
        return contentType;
    }
}
