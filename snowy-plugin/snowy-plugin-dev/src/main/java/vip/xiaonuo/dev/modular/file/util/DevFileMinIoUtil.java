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
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import io.minio.*;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;
import io.minio.messages.*;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.multipart.MultipartFile;
import vip.xiaonuo.common.exception.CommonException;
import vip.xiaonuo.dev.api.DevConfigApi;
import vip.xiaonuo.dev.modular.file.enums.DevFileBucketAuthEnum;

import javax.activation.MimetypesFileTypeMap;
import java.io.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * MINIO文件工具类
 * 参考文档：<a href="http://docs.minio.org.cn/docs/master/java-client-quickstart-guide">参考文档</a>
 *
 * @author xuyuxiang
 * @date 2022/1/2 18:13
 */
@Slf4j
public class DevFileMinIoUtil {

    /**
     * -- GETTER --
     *  获取操作的客户端
     *
     */
    @Getter
    private static MinioClient client;

    private static String defaultBucketName;

    private static final String SNOWY_FILE_MINIO_ACCESS_KEY_KEY = "SNOWY_FILE_MINIO_ACCESS_KEY";
    private static final String SNOWY_FILE_MINIO_SECRET_KEY_KEY = "SNOWY_FILE_MINIO_SECRET_KEY";
    private static final String SNOWY_FILE_MINIO_END_POINT_KEY = "SNOWY_FILE_MINIO_END_POINT";
    private static final String SNOWY_FILE_MINIO_DEFAULT_BUCKET_NAME = "SNOWY_FILE_MINIO_DEFAULT_BUCKET_NAME";

    /** 文件长度未知的标识，传给MINIO表示由其以分片方式上传 */
    private static final long UNKNOWN_OBJECT_SIZE = -1L;

    /** 文件长度未知时的分片大小（10MB），MINIO要求此场景下分片不得小于5MB */
    private static final long UNKNOWN_STREAM_PART_SIZE = 10 * 1024 * 1024L;

    /** 文件长度已知时的分片大小，传-1由MINIO自行推算 */
    private static final long AUTO_PART_SIZE = -1L;


    /**
     * 初始化操作的客户端
     *
     * @author xuyuxiang
     * @date 2022/1/5 23:24
     */
    private static void initClient() {

        DevConfigApi devConfigApi = SpringUtil.getBean(DevConfigApi.class);

        /* accessKey */
        String accessKey = devConfigApi.getValueByKey(SNOWY_FILE_MINIO_ACCESS_KEY_KEY);

        if(ObjectUtil.isEmpty(accessKey)) {
            throw new CommonException("MINIO文件操作客户端未正确配置：accessKey为空");
        }

        /* secretKey */
        String secretKey = devConfigApi.getValueByKey(SNOWY_FILE_MINIO_SECRET_KEY_KEY);

        if(ObjectUtil.isEmpty(secretKey)) {
            throw new CommonException("MINIO文件操作客户端未正确配置：secretKey为空");
        }

        /* endpoint */
        String endpoint = devConfigApi.getValueByKey(SNOWY_FILE_MINIO_END_POINT_KEY);

        if(ObjectUtil.isEmpty(endpoint)) {
            throw new CommonException("MINIO文件操作客户端未正确配置：secretKey为空");
        }

        /* 默认BucketName */
        defaultBucketName = devConfigApi.getValueByKey(SNOWY_FILE_MINIO_DEFAULT_BUCKET_NAME);

        if(ObjectUtil.isEmpty(defaultBucketName)) {
            throw new CommonException("MINIO文件操作客户端未正确配置：defaultBucketName为空");
        }

        client = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
    }

    /**
     * 获取默认存储桶名称
     *
     * @author xuyuxiang
     * @date 2022/6/22 18:05
     **/
    public static String getDefaultBucketName() {
        initClient();
        return defaultBucketName;
    }

    /**
     * 销毁操作的客户端
     *
     * @author xuyuxiang
     * @date 2022/1/5 23:24
     */
    public static void destroyClient() {
        // 无需
    }

    /**
     * 查询存储桶是否存在
     * 例如：传入参数examplebucket-1250000000，返回true代表存在此桶
     *
     * @param bucketName 桶名称
     * @author xuyuxiang
     * @date 2022/1/5 23:24
     */
    public static boolean doesBucketExist(String bucketName) {
        try {
            initClient();
            BucketExistsArgs bucketExistsArgs = BucketExistsArgs.builder().bucket(bucketName).build();
            client.bucketExists(bucketExistsArgs);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
        return false;
    }

    /**
     * 设置预定义策略
     * 预定义策略如公有读、公有读写、私有读
     *
     * @param bucketName 桶名称
     * @param devFileBucketAuthEnum 存储桶权限
     * @author xuyuxiang
     * @date 2022/1/5 23:24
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
     * @date 2022/1/5 23:24
     */
    public static boolean isExistingFile(String bucketName, String key) {
        try {
            initClient();
            GetObjectArgs getObjectArgs = GetObjectArgs.builder().bucket(bucketName).object(key).build();
            InputStream object = client.getObject(getObjectArgs);
            return !ObjectUtil.isEmpty(object);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param file      文件
     * @author xuyuxiang
     * @date 2022/1/5 23:45
     */
    public static void storageFile(String bucketName, String key, File file) {
        BufferedInputStream inputStream;
        try {
            inputStream = FileUtil.getInputStream(file);
        } catch (IORuntimeException e) {
            throw new CommonException("获取文件流异常，名称是：{}", file.getName());
        }
        // 注意：必须传入文件的真实长度，不可依赖流的available()，否则文件会被截断
        doStorageFile(bucketName, key, inputStream, file.length());
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param multipartFile      文件
     * @author xuyuxiang
     * @date 2022/1/5 23:45
     */
    public static void storageFile(String bucketName, String key, MultipartFile multipartFile) {
        InputStream inputStream;
        try {
            inputStream = multipartFile.getInputStream();
        } catch (IOException e) {
            throw new CommonException("获取文件流异常，名称是：{}", multipartFile.getName());
        }
        // 注意：必须传入文件的真实长度，不可依赖流的available()，否则文件会被截断
        doStorageFile(bucketName, key, inputStream, multipartFile.getSize());
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @param bytes      文件字节数组
     * @author xuyuxiang
     * @date 2022/1/5 23:24
     */
    public static void storageFile(String bucketName, String key, byte[] bytes) {
        doStorageFile(bucketName, key, new ByteArrayInputStream(bytes), bytes.length);
    }

    /**
     * 存储文件，不返回地址
     *
     * @param bucketName  桶名称
     * @param key         唯一标示id，例如a.txt, doc/a.txt
     * @param inputStream 文件流
     * @author xuyuxiang
     * @date 2022/1/5 23:24
     */
    public static void storageFile(String bucketName, String key, InputStream inputStream) {
        // 仅凭流无法得知文件真实长度，传-1由MINIO以分片方式上传，切勿使用available()充当长度
        doStorageFile(bucketName, key, inputStream, UNKNOWN_OBJECT_SIZE);
    }

    /**
     * 按已知长度流式存储文件，分片大小交由MINIO推算，不返回地址，结束后关闭文件流
     *
     * @author yubaoshan
     * @date 2026/10/13 16:00
     */
    public static void storageFile(String bucketName, String key, InputStream inputStream, long size) {
        try {
            initClient();
            PutObjectArgs putObjectArgs = PutObjectArgs.builder().bucket(bucketName).object(key)
                    .contentType(getFileContentType(key)).stream(inputStream, size, AUTO_PART_SIZE).build();
            client.putObject(putObjectArgs);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        } finally {
            IoUtil.close(inputStream);
        }
    }

    /**
     * 存储文件的核心方法，所有存储入口最终都汇聚到此处
     *
     * @param bucketName  桶名称
     * @param key         唯一标示id，例如a.txt, doc/a.txt
     * @param inputStream 文件流
     * @param objectSize  文件真实长度，长度未知时传 UNKNOWN_OBJECT_SIZE
     * @author yubaoshan
     * @date 2026/8/25 10:30
     */
    private static void doStorageFile(String bucketName, String key, InputStream inputStream, long objectSize) {
        try {
            initClient();
            // 长度可信时分片大小交由MINIO推算，长度不可信时必须显式指定不小于5MB的分片大小
            boolean sizeTrusted = objectSize > 0;
            long finalObjectSize = sizeTrusted ? objectSize : UNKNOWN_OBJECT_SIZE;
            long finalPartSize = sizeTrusted ? AUTO_PART_SIZE : UNKNOWN_STREAM_PART_SIZE;
            PutObjectArgs putObjectArgs = PutObjectArgs.builder().bucket(bucketName).object(key)
                    .contentType(getFileContentType(key)).stream(inputStream, finalObjectSize, finalPartSize).build();
            client.putObject(putObjectArgs);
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
     * @date 2022/1/5 23:45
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
     * @date 2022/1/5 23:45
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
     * @date 2022/1/5 23:24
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
     * @date 2022/1/5 23:24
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
     * @date 2022/1/5 23:24
     */
    public static byte[] getFileBytes(String bucketName, String key) {
        try {
            initClient();
            GetObjectArgs getObjectArgs = GetObjectArgs.builder().bucket(bucketName).object(key).build();
            InputStream inputStream = client.getObject(getObjectArgs);
            return IoUtil.readBytes(inputStream);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
        }
    }

    /**
     * 获取对象实际大小（字节），对象不存在返回null，连接或鉴权异常直接报错
     *
     * @param bucketName 桶名称
     * @param key        唯一标示id，例如a.txt, doc/a.txt
     * @author yubaoshan
     * @date 2026/10/13 23:50
     */
    public static Long getFileSize(String bucketName, String key) {
        try {
            initClient();
            StatObjectArgs statObjectArgs = StatObjectArgs.builder().bucket(bucketName).object(key).build();
            return client.statObject(statObjectArgs).size();
        } catch (ErrorResponseException e) {
            String errorCode = e.errorResponse().code();
            if ("NoSuchKey".equals(errorCode) || "NoSuchObject".equals(errorCode)) {
                return null;
            }
            throw new CommonException("读取MINIO对象信息失败：{}", e.getMessage());
        } catch (CommonException e) {
            throw e;
        } catch (Exception e) {
            throw new CommonException("读取MINIO对象信息失败：{}", e.getMessage());
        }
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
        InputStream inputStream = null;
        try {
            initClient();
            GetObjectArgs getObjectArgs = GetObjectArgs.builder().bucket(bucketName).object(key).build();
            inputStream = client.getObject(getObjectArgs);
            IoUtil.copy(inputStream, outputStream);
        } catch (CommonException e) {
            throw e;
        } catch (Exception e) {
            throw new CommonException("读取MINIO文件失败：{}", e.getMessage());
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
     * @date 2022/1/5 23:24
     */
    public static void setFileAcl(String bucketName, String key, DevFileBucketAuthEnum devFileBucketAuthEnum) {
        try {
            JSONObject configObject = JSONUtil.createObj().set("Version", "2012-10-17");
            JSONArray statementArray = JSONUtil.createArray();
            JSONArray actionArray = JSONUtil.createArray();
            if(devFileBucketAuthEnum.equals(DevFileBucketAuthEnum.PUBLIC_READ)) {
                actionArray.put("s3:GetObject");
            }
            if(devFileBucketAuthEnum.equals(DevFileBucketAuthEnum.PUBLIC_READ_WRITE)) {
                actionArray.put("s3:GetObject");
                actionArray.put("s3:PutObject");
            }
            JSONObject statementObject = JSONUtil.createObj();
            statementObject.set("Effect", "Allow").set("Principal", JSONUtil.createObj().set("AWS", JSONUtil.createArray().put("*")))
                    .set("Action", actionArray).set("Resource", JSONUtil.createArray().put("arn:aws:s3:::" + bucketName + "/*"));
            statementArray.put(statementObject);
            configObject.set("Statement", statementArray);
            String config = JSONUtil.toJsonStr(configObject);
            SetBucketPolicyArgs setBucketPolicyArgs = SetBucketPolicyArgs.builder().bucket(bucketName).config(config).build();
            client.setBucketPolicy(setBucketPolicyArgs);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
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
     * @date 2022/1/5 23:24
     */
    public static void copyFile(String originBucketName, String originFileKey, String newBucketName, String newFileKey) {
        try {
            initClient();
            CopySource copySource = CopySource.builder().bucket(originBucketName).object(originFileKey).build();
            CopyObjectArgs copyObjectArgs = CopyObjectArgs.builder().source(copySource).bucket(newBucketName).object(newFileKey).build();
            client.copyObject(copyObjectArgs);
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
     * @date 2022/1/5 23:24
     */
    public static String getFileAuthUrl(String bucketName, String key, Long timeoutMillis) {
        try {
            initClient();
            GetPresignedObjectUrlArgs getPresignedObjectUrlArgs = GetPresignedObjectUrlArgs.builder().bucket(bucketName)
                    .object(key).method(Method.GET).expiry(timeoutMillis.intValue()).build();
            return client.getPresignedObjectUrl(getPresignedObjectUrlArgs);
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
     * @date 2022/1/5 23:24
     */
    public static String getFileAuthUrl(String bucketName, String key) {
        try {
            initClient();
            DevConfigApi devConfigApi = SpringUtil.getBean(DevConfigApi.class);
            return devConfigApi.getValueByKey(SNOWY_FILE_MINIO_END_POINT_KEY) + StrUtil.SLASH + bucketName + StrUtil.SLASH + key;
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
     * @date 2022/1/5 23:24
     */
    public static void deleteFile(String bucketName, String key) {
        try {
            initClient();
            RemoveObjectArgs removeObjectArgs = RemoveObjectArgs.builder().bucket(bucketName).object(key).build();
            client.removeObject(removeObjectArgs);
        } catch (Exception e) {
            throw new CommonException(e.getMessage());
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
            ObjectLockConfiguration config = client.getObjectLockConfiguration(GetObjectLockConfigurationArgs.builder().bucket(bucket).build());
            result.set("lockEnabled", true);
            if (config != null && config.mode() != null && config.duration() != null) {
                result.set("defaultMode", config.mode().name()).set(RetentionDurationUnit.YEARS.equals(config.duration().unit())
                        ? "defaultYears" : "defaultDays", config.duration().duration());
            }
        } catch (ErrorResponseException e) {
            // 桶未开启对象锁时服务端返回ObjectLockConfigurationNotFoundError
            result.set("lockEnabled", false).set("lockError", e.errorResponse().code());
        } catch (Exception e) {
            throw new CommonException("查询MINIO桶对象锁配置失败：{}", e.getMessage());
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
            VersioningConfiguration config = client.getBucketVersioning(GetBucketVersioningArgs.builder().bucket(bucketName).build());
            return config == null || config.status() == null ? "OFF" : config.status().name();
        } catch (Exception e) {
            throw new CommonException("查询MINIO桶版本控制失败：{}", e.getMessage());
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
            for (Result<Item> itemResult : client.listObjects(ListObjectsArgs.builder().bucket(bucketName).prefix(key)
                    .includeVersions(true).recursive(true).build())) {
                Item item = itemResult.get();
                if (key.equals(item.objectName())) {
                    versionList.add(item.isDeleteMarker() ? "#" + item.versionId() : item.versionId());
                }
            }
            return versionList;
        } catch (Exception e) {
            throw new CommonException("列出MINIO对象版本失败：{}", e.getMessage());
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
                if (on) {
                    client.enableObjectLegalHold(EnableObjectLegalHoldArgs.builder().bucket(bucketName).object(key).versionId(versionId).build());
                } else {
                    client.disableObjectLegalHold(DisableObjectLegalHoldArgs.builder().bucket(bucketName).object(key).versionId(versionId).build());
                }
            } catch (Exception e) {
                throw new CommonException("{}MINIO对象法律保留失败（版本{}）：{}", on ? "设置" : "解除", versionId, e.getMessage());
            }
            count++;
        }
        return count;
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
            Retention retention = client.getObjectRetention(GetObjectRetentionArgs.builder().bucket(bucketName).object(key).versionId(versionId).build());
            if (retention == null || retention.retainUntilDate() == null || retention.mode() == null) {
                return null;
            }
            return JSONUtil.createObj().set("mode", retention.mode().name()).set("retainUntil", retention.retainUntilDate().toInstant().toEpochMilli());
        } catch (ErrorResponseException e) {
            if (e.response() != null && e.response().code() == 404) {
                return null;
            }
            throw new CommonException("查询MINIO对象保留期失败：{}", e.getMessage());
        } catch (Exception e) {
            throw new CommonException("查询MINIO对象保留期失败：{}", e.getMessage());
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
            if (currentActive && RetentionMode.COMPLIANCE.name().equals(current.getStr("mode"))) {
                // COMPLIANCE保留期谁都改不了，原样保留
                log.warn("MINIO对象{}版本{}已是COMPLIANCE保留期，跳过", key, versionId);
                continue;
            }
            if (target == null ? !currentActive : (currentActive && currentUntil == target.toEpochMilli())) {
                continue;
            }
            Retention retention = target == null ? new Retention() : new Retention(RetentionMode.GOVERNANCE, ZonedDateTime.ofInstant(target, ZoneOffset.UTC));
            try {
                client.setObjectRetention(SetObjectRetentionArgs.builder().bucket(bucketName).object(key).versionId(versionId)
                        .config(retention).bypassGovernanceMode(true).build());
            } catch (Exception e) {
                throw new CommonException("{}MINIO对象保留期失败（版本{}）：{}", target == null ? "清除" : "设置", versionId, e.getMessage());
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
            boolean exists = !listKeyVersions(bucketName, key).isEmpty();
            deleteFile(bucketName, key);
            return exists ? 1 : 0;
        }
        int count = 0;
        for (String version : listKeyVersions(bucketName, key)) {
            String versionId = StrUtil.removePrefix(version, "#");
            RemoveObjectArgs removeObjectArgs = RemoveObjectArgs.builder().bucket(bucketName).object(key).versionId(versionId)
                    .bypassGovernanceMode(bypassGovernance).build();
            try {
                client.removeObject(removeObjectArgs);
            } catch (Exception e) {
                // 被拒时看是否法律保留，是则解除后重删；保留期内（未带绕过或COMPLIANCE）的照实报错
                if (version.startsWith("#") || !isLegalHoldOn(bucketName, key, versionId)) {
                    throw new CommonException("删除MINIO对象版本{}失败：{}", versionId, e.getMessage());
                }
                try {
                    client.disableObjectLegalHold(DisableObjectLegalHoldArgs.builder().bucket(bucketName).object(key).versionId(versionId).build());
                    client.removeObject(removeObjectArgs);
                } catch (Exception retryError) {
                    // 仍删不掉（如还在保留期内）时把法律保留加回去，不留下被削弱的对象
                    try {
                        client.enableObjectLegalHold(EnableObjectLegalHoldArgs.builder().bucket(bucketName).object(key).versionId(versionId).build());
                    } catch (Exception restoreError) {
                        log.warn("恢复MINIO对象{}版本{}的法律保留失败：{}", key, versionId, restoreError.getMessage());
                    }
                    throw new CommonException("解除法律保留后删除MINIO对象版本{}失败：{}", versionId, retryError.getMessage());
                }
            }
            count++;
        }
        int remain = listKeyVersions(bucketName, key).size();
        if (remain > 0) {
            throw new CommonException("MINIO对象{}仍有{}个版本未删除", key, remain);
        }
        return count;
    }

    /**
     * 查询对象某个版本是否处于法律保留，查询失败按未保留处理
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    private static boolean isLegalHoldOn(String bucketName, String key, String versionId) {
        try {
            return client.isObjectLegalHoldEnabled(IsObjectLegalHoldEnabledArgs.builder().bucket(bucketName).object(key).versionId(versionId).build());
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 根据文件名获取ContentType
     *
     * @author xuyuxiang
     * @date 2022/1/6 11:27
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
