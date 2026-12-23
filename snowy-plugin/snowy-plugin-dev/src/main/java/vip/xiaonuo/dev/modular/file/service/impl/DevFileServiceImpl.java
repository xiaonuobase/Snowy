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
package vip.xiaonuo.dev.modular.file.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.collection.CollStreamUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.img.ImgUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.IoUtil;
import cn.hutool.core.util.*;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.http.ContentType;
import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.hutool.system.SystemUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.multipart.MultipartFile;
import vip.xiaonuo.common.enums.CommonDeleteFlagEnum;
import vip.xiaonuo.common.exception.CommonException;
import vip.xiaonuo.common.page.CommonPageRequest;
import vip.xiaonuo.common.pojo.CommonResult;
import vip.xiaonuo.common.prop.CommonProperties;
import vip.xiaonuo.common.util.CommonDownloadUtil;
import vip.xiaonuo.common.util.CommonResponseUtil;
import vip.xiaonuo.dev.api.DevConfigApi;
import vip.xiaonuo.dev.api.DevFileDeleteGuardApi;
import vip.xiaonuo.dev.api.enums.DevFileCleanupResultEnum;
import vip.xiaonuo.dev.modular.file.entity.DevFile;
import vip.xiaonuo.dev.modular.file.enums.DevFileBucketAuthEnum;
import vip.xiaonuo.dev.modular.file.enums.DevFileEngineTypeEnum;
import vip.xiaonuo.dev.modular.file.enums.DevFileUploadStateEnum;
import vip.xiaonuo.dev.modular.file.mapper.DevFileMapper;
import vip.xiaonuo.dev.modular.file.param.*;
import vip.xiaonuo.dev.modular.file.service.DevFileService;
import vip.xiaonuo.dev.modular.file.util.*;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 文件Service接口实现类
 *
 * @author xuyuxiang
 * @date 2022/2/23 18:43
 **/
@Slf4j
@Service
public class DevFileServiceImpl extends ServiceImpl<DevFileMapper, DevFile> implements DevFileService {

    @Resource
    private CommonProperties commonProperties;

    @Resource
    private DevConfigApi devConfigApi;

    /** 补生成缩略图时读回的文件大小上限（KB），超过跳过，避免大文件整读进内存 */
    private static final long THUMBNAIL_MAX_SIZE_KB = 20 * 1024;

    /** 缩略图边长（像素），与上传时生成的缩略图一致 */
    private static final int THUMBNAIL_SIZE = 100;

    /** 文件下载签名密钥 */
    private static final String FILE_DOWNLOAD_SIGN_SECRET = "snowy_file_download_secret_key_2025";

    /** 文件扩展信息中的预留上传字段 */
    private static final String UPLOAD_RESERVATION_KEY = "uploadReservation";

    /** 文件扩展信息中的复用来源字段 */
    private static final String SHARED_FROM_KEY = "sharedFrom";

    /** 文件扩展信息中的已被复用标记 */
    private static final String SHARED_KEY = "shared";

    /** 本地存储目录（Windows）配置键 */
    private static final String SNOWY_FILE_LOCAL_FOLDER_FOR_WINDOWS_KEY = "SNOWY_FILE_LOCAL_FOLDER_FOR_WINDOWS";

    /** 本地存储目录（Unix）配置键 */
    private static final String SNOWY_FILE_LOCAL_FOLDER_FOR_UNIX_KEY = "SNOWY_FILE_LOCAL_FOLDER_FOR_UNIX";

    /** 阿里云地域节点配置键 */
    private static final String SNOWY_FILE_ALIYUN_END_POINT_KEY = "SNOWY_FILE_ALIYUN_END_POINT";

    /** 腾讯云地域配置键 */
    private static final String SNOWY_FILE_TENCENT_REGION_ID_KEY = "SNOWY_FILE_TENCENT_REGION_ID";

    /** MINIO服务地址配置键 */
    private static final String SNOWY_FILE_MINIO_END_POINT_KEY = "SNOWY_FILE_MINIO_END_POINT";

    /** RUSTFS服务地址配置键 */
    private static final String SNOWY_FILE_RUSTFS_END_POINT_KEY = "SNOWY_FILE_RUSTFS_END_POINT";

    /** RUSTFS区域配置键 */
    private static final String SNOWY_FILE_RUSTFS_REGION_KEY = "SNOWY_FILE_RUSTFS_REGION";

    /** FTP主机配置键 */
    private static final String SNOWY_FILE_FTP_HOST_KEY = "SNOWY_FILE_FTP_HOST";

    /** FTP端口配置键 */
    private static final String SNOWY_FILE_FTP_PORT_KEY = "SNOWY_FILE_FTP_PORT";

    /** FTP基础路径配置键 */
    private static final String SNOWY_FILE_FTP_BASE_PATH_KEY = "SNOWY_FILE_FTP_BASE_PATH";

    /** FTP用户名配置键 */
    private static final String SNOWY_FILE_FTP_USERNAME_KEY = "SNOWY_FILE_FTP_USERNAME";

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public String prepareUpload(String engine, String fileName, Long size, String ownerId) {
        return prepareUpload(engine, fileName, size, ownerId, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public String prepareUpload(String engine, String fileName, Long size, String ownerId, boolean isDownloadAuth) {
        if (StrUtil.hasBlank(fileName, ownerId) || ObjectUtil.isNull(size) || size < 0) {
            throw new CommonException("预留上传信息不完整");
        }
        String type = StrUtil.blankToDefault(engine, DevFileEngineTypeEnum.LOCAL.getValue());
        DevFileEngineTypeEnum engineType = Arrays.stream(DevFileEngineTypeEnum.values())
                .filter(item -> item.getValue().equals(type))
                .findFirst()
                .orElseThrow(() -> new CommonException("不支持的文件引擎：{}", type));
        String bucket = switch (engineType) {
            case LOCAL -> "defaultBucketName";
            case ALIYUN -> DevFileAliyunUtil.getDefaultBucketName();
            case TENCENT -> DevFileTencentUtil.getDefaultBucketName();
            case MINIO -> DevFileMinIoUtil.getDefaultBucketName();
            case RUSTFS -> DevFileRustFsUtil.getDefaultBucketName();
            case FTP -> DevFileFtpUtil.getDefaultBucketName();
        };
        String id = IdWorker.getIdStr();
        DevFile file = buildStreamDevFile(id, type, bucket, genFileKeyByName(id, fileName), fileName, size, "", getBackendUrl(), isDownloadAuth);
        // 审计列是20位用户ID，完整的C端/访客身份放元信息，下载按完整身份判断
        String auditId = StrUtil.removePrefix(ownerId, "client_");
        if (auditId.matches("[0-9]{1,20}")) {
            file.setCreateUser(auditId);
        }
        JSONObject reservation = JSONUtil.createObj()
                .set("state", DevFileUploadStateEnum.PENDING.getValue())
                .set("size", size)
                .set("ownerId", ownerId)
                .set("binding", uploadBinding(type));
        file.setExtJson(JSONUtil.createObj().set(UPLOAD_RESERVATION_KEY, reservation).toString());
        if (!save(file)) {
            throw new CommonException("预留文件记录保存失败");
        }
        return id;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void writePreparedUpload(String fileId, MultipartFile file) {
        DevFile record = baseMapper.selectIncludingDeleted(fileId);
        JSONObject reservation = reservation(record);
        if (isDeleted(record) || !isUploadState(reservation, DevFileUploadStateEnum.PENDING)) {
            throw new CommonException("预留上传已完成或不存在");
        }
        if (ObjectUtil.isNull(file) || !Objects.equals(record.getName(), StrUtil.blankToDefault(file.getOriginalFilename(), "未命名文件"))
                || !Objects.equals(reservation.getLong("size"), file.getSize())) {
            throw new CommonException("文件与预留信息不一致");
        }
        requireUploadBinding(record, reservation);
        String bucket = record.getBucket();
        String key = record.getFileKey();
        String url;
        try (InputStream input = file.getInputStream()) {
            switch (resolveEngineType(record.getEngine(), bucket, key)) {
                case LOCAL -> url = DevFileLocalUtil.storageFileWithReturnUrl(bucket, key, input);
                case ALIYUN -> {
                    DevFileAliyunUtil.storageFile(bucket, key, input, file.getSize());
                    DevFileAliyunUtil.setFileAcl(bucket, key, DevFileBucketAuthEnum.PRIVATE);
                    url = DevFileAliyunUtil.getFileAuthUrl(bucket, key);
                }
                case TENCENT -> {
                    DevFileTencentUtil.storageFile(bucket, key, input, file.getSize());
                    DevFileTencentUtil.setFileAcl(bucket, key, DevFileBucketAuthEnum.PRIVATE);
                    url = DevFileTencentUtil.getFileAuthUrl(bucket, key);
                }
                case MINIO -> {
                    DevFileMinIoUtil.storageFile(bucket, key, input, file.getSize());
                    url = DevFileMinIoUtil.getFileAuthUrl(bucket, key);
                }
                case RUSTFS -> {
                    DevFileRustFsUtil.storageFile(bucket, key, input, file.getSize());
                    url = DevFileRustFsUtil.getFileAuthUrl(bucket, key);
                }
                case FTP -> {
                    DevFileFtpUtil.storageFile(bucket, key, input);
                    url = DevFileFtpUtil.getFileAuthUrl(bucket, key);
                }
                default -> throw new CommonException("不支持的文件引擎：{}", record.getEngine());
            }
        } catch (IOException e) {
            throw new CommonException("读取上传文件失败");
        }
        reservation.set("state", DevFileUploadStateEnum.READY.getValue());
        JSONObject ext = JSONUtil.parseObj(record.getExtJson()).set(UPLOAD_RESERVATION_KEY, reservation);
        if (!update(new LambdaUpdateWrapper<DevFile>().eq(DevFile::getId, fileId)
                .set(DevFile::getStoragePath, url).set(DevFile::getExtJson, ext.toString()))) {
            throw new CommonException("上传完成状态保存失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String cleanupPreparedUpload(String fileId) {
        DevFile record = tryLockPreparedUpload(fileId);
        if (ObjectUtil.isNull(record)) {
            // 未取到记录时，区分已物理删除和正被其他事务写入
            return baseMapper.countIncludingDeleted(fileId) == 0
                    ? DevFileCleanupResultEnum.DELETED.getValue() : DevFileCleanupResultEnum.WAIT.getValue();
        }
        JSONObject reservation = reservation(record);
        if (ObjectUtil.isNull(reservation)) {
            throw new CommonException("文件不是可回收的预留上传");
        }
        if (isUploadState(reservation, DevFileUploadStateEnum.READY)) {
            return DevFileCleanupResultEnum.RETAINED.getValue();
        }
        if (!isUploadState(reservation, DevFileUploadStateEnum.PENDING)) {
            throw new CommonException("预留上传状态不合法");
        }
        requireUploadBinding(record, reservation);
        // 预留后未写入时没有物理文件，只删除记录
        if (ObjectUtil.isNull(getFileSize(record.getEngine(), record.getBucket(), record.getFileKey()))) {
            checkDeleteGuard(List.of(fileId), true);
            baseMapper.deleteAbsoluteById(fileId);
            return DevFileCleanupResultEnum.DELETED.getValue();
        }
        DevFileIdParam param = new DevFileIdParam();
        param.setId(fileId);
        deleteAbsolute(param);
        return DevFileCleanupResultEnum.DELETED.getValue();
    }

    /**
     * 限时锁定预留文件，正被其他事务写入时返回空
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private DevFile tryLockPreparedUpload(String fileId) {
        TransactionStatus status = TransactionAspectSupport.currentTransactionStatus();
        Object savepoint = status.createSavepoint();
        try {
            return baseMapper.lockPreparedCleanup(fileId);
        } catch (DataAccessException e) {
            // 各数据库锁等待超时的异常类型不一致，统一回滚到保存点，由回收任务稍后重试
            status.rollbackToSavepoint(savepoint);
            log.warn(">>> 预留文件暂时无法锁定，等待下次回收，文件id：{}，原因：{}", fileId, e.getMessage());
            return null;
        }
    }

    @Override
    public boolean isFileOwnedBy(String fileId, String ownerId) {
        return StrUtil.isNotBlank(fileId) && isFileOwner(getById(fileId), ownerId);
    }

    @Override
    @Transactional(propagation = Propagation.NESTED, rollbackFor = Exception.class)
    public void writePreparedDerivedUpload(String fileId, MultipartFile file, String parentFileId) {
        if (StrUtil.isBlank(parentFileId) || ObjectUtil.isNull(baseMapper.selectIncludingDeleted(parentFileId))) {
            throw new CommonException("原文件不存在");
        }
        writePreparedUpload(fileId, file);
        bindDerivedUpload(fileId, parentFileId);
    }

    /**
     * 绑定派生文件与原文件
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private void bindDerivedUpload(String fileId, String parentFileId) {
        if (StrUtil.hasBlank(fileId, parentFileId) || fileId.equals(parentFileId)) {
            throw new CommonException("派生文件关系不合法");
        }
        // 始终先锁原文件，再锁派生文件，与原文件级联回收顺序保持一致
        DevFile parent = baseMapper.selectIncludingDeleted(parentFileId);
        DevFile child = baseMapper.selectIncludingDeleted(fileId);
        JSONObject upload = reservation(child);
        JSONObject parentUpload = reservation(parent);
        if (isDeleted(child) || !isUploadState(upload, DevFileUploadStateEnum.READY)
                || StrUtil.isNotBlank(upload.getStr("parentFileId"))
                || !isFileOwner(parent, upload.getStr("ownerId"))
                || (ObjectUtil.isNotNull(parentUpload) && StrUtil.isNotBlank(parentUpload.getStr("parentFileId")))) {
            throw new CommonException("派生文件未就绪、归属不符或已绑定");
        }
        upload.set("parentFileId", parentFileId);
        JSONObject ext = JSONUtil.parseObj(child.getExtJson()).set(UPLOAD_RESERVATION_KEY, upload);
        if (!update(new LambdaUpdateWrapper<DevFile>().eq(DevFile::getId, fileId).set(DevFile::getExtJson, ext.toString()))) {
            throw new CommonException("派生文件绑定失败");
        }
    }

    /**
     * 判断文件是否属于指定用户
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private boolean isFileOwner(DevFile file, String ownerId) {
        if (isDeleted(file) || StrUtil.isBlank(ownerId)) {
            return false;
        }
        JSONObject upload = reservation(file);
        if (ObjectUtil.isNotNull(upload)) {
            return isUploadState(upload, DevFileUploadStateEnum.READY) && ownerId.equals(upload.getStr("ownerId"));
        }
        return ownerId.equals(file.getCreateUser());
    }

    /**
     * 判断文件记录是否不存在或已逻辑删除
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private boolean isDeleted(DevFile file) {
        return ObjectUtil.isNull(file) || CommonDeleteFlagEnum.DELETED.name().equals(file.getDeleteFlag());
    }

    /**
     * 判断预留信息是否处于指定状态
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private boolean isUploadState(JSONObject reservation, DevFileUploadStateEnum state) {
        return ObjectUtil.isNotNull(reservation) && state.getValue().equals(reservation.getStr("state"));
    }

    /**
     * 获取文件的预留信息
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private JSONObject reservation(DevFile file) {
        if (ObjectUtil.isNull(file) || StrUtil.isBlank(file.getExtJson())) {
            return null;
        }
        return JSONUtil.parseObj(file.getExtJson()).getJSONObject(UPLOAD_RESERVATION_KEY);
    }

    /**
     * 校验存储配置与预留时是否一致
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private void requireUploadBinding(DevFile file, JSONObject reservation) {
        if (!Objects.equals(reservation.getStr("binding"), uploadBinding(file.getEngine()))) {
            throw new CommonException("文件存储目标已变化，保留预留记录并停止操作");
        }
    }

    /**
     * 计算存储配置摘要
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private String uploadBinding(String type) {
        DevFileEngineTypeEnum engineType = Arrays.stream(DevFileEngineTypeEnum.values())
                .filter(item -> item.getValue().equals(type))
                .findFirst()
                .orElseThrow(() -> new CommonException("不支持的文件引擎：{}", type));
        List<String> keys = switch (engineType) {
            case LOCAL -> List.of(SystemUtil.getOsInfo().isWindows() ? SNOWY_FILE_LOCAL_FOLDER_FOR_WINDOWS_KEY : SNOWY_FILE_LOCAL_FOLDER_FOR_UNIX_KEY);
            case ALIYUN -> List.of(SNOWY_FILE_ALIYUN_END_POINT_KEY);
            case TENCENT -> List.of(SNOWY_FILE_TENCENT_REGION_ID_KEY);
            case MINIO -> List.of(SNOWY_FILE_MINIO_END_POINT_KEY);
            case RUSTFS -> List.of(SNOWY_FILE_RUSTFS_END_POINT_KEY, SNOWY_FILE_RUSTFS_REGION_KEY);
            case FTP -> List.of(SNOWY_FILE_FTP_HOST_KEY, SNOWY_FILE_FTP_PORT_KEY, SNOWY_FILE_FTP_BASE_PATH_KEY, SNOWY_FILE_FTP_USERNAME_KEY);
        };
        TreeMap<String, String> target = new TreeMap<>();
        target.put("engine", type);
        keys.forEach(key -> target.put(key, devConfigApi.getValueByKey(key)));
        return DigestUtil.sha256Hex(JSONUtil.toJsonStr(target));
    }

    @Override
    public String uploadReturnId(String engine, MultipartFile file) {
        return this.storageFile(engine, file, true,  true);
    }

    @Override
    public String uploadReturnIdWithValidation(String engine, MultipartFile file, List<String> allowedExtensions) {
        validateFileExtension(file, allowedExtensions);
        return this.storageFile(engine, file, true, true);
    }

    @Override
    public String uploadReturnUrl(String engine, MultipartFile file) {
        return this.storageFile(engine, file, false, false);
    }

    @Override
    public String uploadReturnUrlWithValidation(String engine, MultipartFile file, List<String> allowedExtensions) {
        validateFileExtension(file, allowedExtensions);
        return this.storageFile(engine, file, false, false);
    }

    @Override
    public Page<DevFile> page(DevFilePageParam devFilePageParam) {
        QueryWrapper<DevFile> queryWrapper = new QueryWrapper<DevFile>().checkSqlInjection();
        if(ObjectUtil.isNotEmpty(devFilePageParam.getEngine())) {
            queryWrapper.lambda().eq(DevFile::getEngine, devFilePageParam.getEngine());
        }
        if(ObjectUtil.isNotEmpty(devFilePageParam.getSearchKey())) {
            queryWrapper.lambda().like(DevFile::getName, devFilePageParam.getSearchKey());
        }
        return this.page(CommonPageRequest.defaultPage(), queryWrapper);
    }

    @Override
    public List<DevFile> list(DevFileListParam devFileListParam) {
        QueryWrapper<DevFile> queryWrapper = new QueryWrapper<DevFile>().checkSqlInjection();
        if(ObjectUtil.isNotEmpty(devFileListParam.getEngine())) {
            queryWrapper.lambda().eq(DevFile::getEngine, devFileListParam.getEngine());
        }
        if(ObjectUtil.isNotEmpty(devFileListParam.getSearchKey())) {
            queryWrapper.lambda().like(DevFile::getName, devFileListParam.getSearchKey());
        }
        return this.list(queryWrapper);
    }

    @Override
    public void download(DevFileDownloadParam devFileDownloadParam, HttpServletResponse response) throws IOException {
        // 验证签名
        if (!verifyDownloadSign(devFileDownloadParam.getId(), devFileDownloadParam.getSign())) {
            CommonResponseUtil.renderError(response, "下载链接无效，请使用正确的下载地址");
            return;
        }
        DevFileIdParam devFileIdParam = new DevFileIdParam();
        devFileIdParam.setId(devFileDownloadParam.getId());
        unifiedDownload(devFileIdParam, response, false);
    }

    @Override
    public void authDownload(DevFileIdParam devFileIdParam, HttpServletResponse response) throws IOException {
        unifiedDownload(devFileIdParam, response, true);
    }

    // 统一下载
    private void unifiedDownload(DevFileIdParam devFileIdParam, HttpServletResponse response,  boolean isDownloadAuth)  throws IOException{
        DevFile devFile;
        try {
            devFile = this.queryEntity(devFileIdParam.getId());
        } catch (Exception e) {
            CommonResponseUtil.renderError(response, e.getMessage());
            return;
        }
        if (BooleanUtil.isTrue(devFile.getIsDownloadAuth()) && !isDownloadAuth){
            CommonResponseUtil.renderError(response, "该文件需要授权下载，请使用授权接口authDownload进行下载！");
            return;
        }
        // 预留上传的文件只允许归属人在上传完成后下载，存量文件沿用原有规则
        JSONObject upload = reservation(devFile);
        if (ObjectUtil.isNotNull(upload)) {
            if (!isUploadState(upload, DevFileUploadStateEnum.READY)) {
                CommonResponseUtil.renderError(response, "文件上传尚未完成");
                return;
            }
            if (isDownloadAuth && (!StpUtil.isLogin() || !isFileOwner(devFile, StpUtil.getLoginIdAsString()))) {
                CommonResponseUtil.renderError(response, "无权下载该文件");
                return;
            }
        }
        String engine = devFile.getEngine();
        boolean knownEngine = Arrays.stream(DevFileEngineTypeEnum.values()).anyMatch(item -> item.getValue().equals(engine));
        if (knownEngine) {
            streamDownload(devFile, response);
        } else {
            String storagePath = devFile.getStoragePath();
            CommonDownloadUtil.download(devFile.getName(), HttpUtil.downloadBytes(storagePath), response);
        }
    }

    /**
     * 边读存储边输出文件并带上实际大小（前端据此显示进度），本地文件按存储路径读取，响应头与CommonDownloadUtil一致
     *
     * @author yubaoshan
     * @date 2026/10/14 01:30
     */
    private void streamDownload(DevFile devFile, HttpServletResponse response) throws IOException {
        boolean isLocal = DevFileEngineTypeEnum.LOCAL.getValue().equals(devFile.getEngine());
        File localFile = isLocal ? FileUtil.file(devFile.getStoragePath()) : null;
        Long fileSize;
        try {
            // 先取实际大小，文件不存在时还未写响应头，能正常返回错误信息
            fileSize = isLocal ? (FileUtil.isFile(localFile) ? localFile.length() : null)
                    : this.getFileSize(devFile.getEngine(), devFile.getBucket(), devFile.getFileKey());
        } catch (Exception e) {
            CommonResponseUtil.renderError(response, e.getMessage());
            return;
        }
        if (ObjectUtil.isNull(fileSize)) {
            CommonResponseUtil.renderError(response, "找不到存储的文件，id值为：" + devFile.getId());
            return;
        }
        response.setHeader("Content-Disposition", "attachment;filename=" + URLUtil.encode(devFile.getName()));
        response.setContentLengthLong(fileSize);
        response.setHeader("Access-Control-Allow-Origin", "*");
        response.setHeader("Access-Control-Expose-Headers", "Content-Disposition");
        response.setContentType("application/octet-stream;charset=UTF-8");
        OutputStream outputStream = response.getOutputStream();
        try {
            if (isLocal) {
                try (InputStream inputStream = FileUtil.getInputStream(localFile)) {
                    IoUtil.copy(inputStream, outputStream);
                }
            } else {
                this.writeFileToStream(devFile.getEngine(), devFile.getBucket(), devFile.getFileKey(), outputStream);
            }
        } catch (Exception e) {
            // 已开始输出文件内容时无法再返回错误信息，前端会因内容长度不足判定失败
            if (response.isCommitted()) {
                log.warn(">>> 文件下载中断，文件id：{}，原因：{}", devFile.getId(), e.getMessage());
                return;
            }
            // 已取得字节输出流，不能再用字符流输出，改回JSON后直接写字节
            response.resetBuffer();
            response.setContentLengthLong(-1);
            response.setCharacterEncoding(CharsetUtil.UTF_8);
            response.setContentType(ContentType.JSON.toString());
            outputStream.write(JSONUtil.toJsonStr(CommonResult.error(e.getMessage())).getBytes(StandardCharsets.UTF_8));
        }
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void delete(List<DevFileIdParam> devFileIdParamList) {
        List<String> devFileIdList = CollStreamUtil.toList(devFileIdParamList, DevFileIdParam::getId);
        checkDeleteGuard(devFileIdList, false);
        this.removeByIds(devFileIdList);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void deleteAbsolute(DevFileIdParam devFileIdParam) {
        if (ObjectUtil.isNull(devFileIdParam) || StrUtil.isBlank(devFileIdParam.getId())) {
            throw new CommonException("待删除文件编号不能为空");
        }
        // 已物理删除视为成功，保证回收任务重试时可重复执行
        DevFile devFile = this.baseMapper.selectIncludingDeleted(devFileIdParam.getId());
        if (ObjectUtil.isNull(devFile)) {
            return;
        }
        checkDeleteGuard(List.of(devFile.getId()), true);
        JSONObject upload = reservation(devFile);
        if (ObjectUtil.isNotNull(upload)) {
            requireUploadBinding(devFile, upload);
        }
        // 派生文件随原文件一并回收
        for (String derivedId : this.baseMapper.selectDerivedIds(devFile.getId())) {
            DevFileIdParam derivedParam = new DevFileIdParam();
            derivedParam.setId(derivedId);
            deleteAbsolute(derivedParam);
        }
        deleteStorageAndRecord(devFile);
    }

    /**
     * 删除存储对象与文件记录，还有其他记录共用该对象时只删本条记录
     *
     * @author yubaoshan
     * @date 2026/10/26 14:00
     */
    private void deleteStorageAndRecord(DevFile devFile) {
        // 按内容复用后多条记录可能共用一个存储对象，还有其他记录在用时只删本条记录，不删对象
        if (countOtherReferences(devFile) > 0) {
            this.baseMapper.deleteAbsoluteById(devFile.getId());
            return;
        }
        try {
            // 存储引擎
            String engine = devFile.getEngine();
            // 存储桶名称
            String bucketName = devFile.getBucket();
            // 文件key
            String fileKey = devFile.getFileKey();
            // 根据存储引擎删除文件
            if (DevFileEngineTypeEnum.LOCAL.getValue().equals(engine)) {
                DevFileLocalUtil.deleteFile(bucketName, fileKey);
            } else if (DevFileEngineTypeEnum.ALIYUN.getValue().equals(engine)) {
                DevFileAliyunUtil.deleteFile(bucketName, fileKey);
            } else if (DevFileEngineTypeEnum.TENCENT.getValue().equals(engine)) {
                DevFileTencentUtil.deleteFile(bucketName, fileKey);
            } else if (DevFileEngineTypeEnum.MINIO.getValue().equals(engine)) {
                DevFileMinIoUtil.deleteFile(bucketName, fileKey);
            } else if (DevFileEngineTypeEnum.RUSTFS.getValue().equals(engine)) {
                DevFileRustFsUtil.deleteFile(bucketName, fileKey);
            } else if (DevFileEngineTypeEnum.FTP.getValue().equals(engine)) {
                DevFileFtpUtil.deleteFile(bucketName, fileKey);
            } else {
                log.error("未知存储引擎：{}", engine);
            }
        } catch (Exception e) {
            log.error("文件删除失败：{}，路径：{}", devFile.getName(), devFile.getStoragePath(), e);
            throw new CommonException("文件删除失败"); // 触发事务回滚
        }
        this.baseMapper.deleteAbsoluteById(devFile.getId());
    }

    /**
     * 存储文件
     *
     * @author xuyuxiang
     * @date 2022/6/16 16:24
     **/
    private String storageFile(String engine, MultipartFile file, boolean returnFileId, Boolean isDownloadAuth) {

        // 如果引擎为空，默认使用本地
        if(ObjectUtil.isEmpty(engine)) {
            engine = DevFileEngineTypeEnum.LOCAL.getValue();
        }

        // 生成id
        String fileId = IdWorker.getIdStr();

        // 存储桶名称
        String bucketName;

        String fileKey = genFileKey(fileId, file);

        // 定义存储的url，本地文件返回文件实际路径，其他引擎返回网络地址
        String storageUrl;

        // 根据引擎类型执行不同方法
        if(engine.equals(DevFileEngineTypeEnum.LOCAL.getValue())) {

            // 使用固定名称defaultBucketName
            bucketName = "defaultBucketName";
            storageUrl = DevFileLocalUtil.storageFileWithReturnUrl(bucketName, fileKey, file);
        } else if(engine.equals(DevFileEngineTypeEnum.ALIYUN.getValue())) {

            // 使用阿里云默认配置的bucketName
            bucketName = DevFileAliyunUtil.getDefaultBucketName();
            storageUrl = DevFileAliyunUtil.storageFileWithReturnUrl(bucketName, fileKey, file);
        } else if(engine.equals(DevFileEngineTypeEnum.TENCENT.getValue())) {

            // 使用腾讯云默认配置的bucketName
            bucketName = DevFileTencentUtil.getDefaultBucketName();
            storageUrl = DevFileTencentUtil.storageFileWithReturnUrl(bucketName, fileKey, file);
        } else if(engine.equals(DevFileEngineTypeEnum.MINIO.getValue())) {

            // 使用MINIO默认配置的bucketName
            bucketName = DevFileMinIoUtil.getDefaultBucketName();
            storageUrl = DevFileMinIoUtil.storageFileWithReturnUrl(bucketName, fileKey, file);
        } else if(engine.equals(DevFileEngineTypeEnum.RUSTFS.getValue())) {

            // 使用RUSTFS默认配置的bucketName
            bucketName = DevFileRustFsUtil.getDefaultBucketName();
            storageUrl = DevFileRustFsUtil.storageFileWithReturnUrl(bucketName, fileKey, file);
        } else if(engine.equals(DevFileEngineTypeEnum.FTP.getValue())) {

            // 使用FTP默认配置的bucketName
            bucketName = DevFileFtpUtil.getDefaultBucketName();
            storageUrl = DevFileFtpUtil.storageFileWithReturnUrl(bucketName, fileKey, file);
        } else {
            throw new CommonException("不支持的文件引擎：{}", engine);
        }

        // 将文件信息保存到数据库
        DevFile devFile = new DevFile();

        // 设置文件id
        devFile.setId(fileId);

        // 设置存储引擎类型
        devFile.setEngine(engine);
        devFile.setBucket(bucketName);
        devFile.setFileKey(fileKey);
        devFile.setName(file.getOriginalFilename());
        String suffix = ObjectUtil.isNotEmpty(file.getOriginalFilename())?StrUtil.subAfter(file.getOriginalFilename(),
                StrUtil.DOT, true):null;
        devFile.setSuffix(suffix);
        devFile.setSizeKb(Convert.toStr(NumberUtil.div(new BigDecimal(file.getSize()), BigDecimal.valueOf(1024))
                .setScale(0,  RoundingMode.HALF_UP )));
        devFile.setSizeInfo(FileUtil.readableFileSize(file.getSize()));
        devFile.setObjName(ObjectUtil.isNotEmpty(devFile.getSuffix())?fileId + StrUtil.DOT + devFile.getSuffix():null);
        // 如果是图片，则压缩生成缩略图
        if(ObjectUtil.isNotEmpty(suffix)) {
            if(isPic(suffix)) {
                try {
                    devFile.setThumbnail(ImgUtil.toBase64DataUri(ImgUtil.scale(ImgUtil.toImage(file.getBytes()),
                            100, 100, null), suffix));
                } catch (Exception ignored) {
                }
            }
        }
        // 存储路径
        devFile.setStoragePath(storageUrl);

        // 定义下载地址
        String downloadUrl;
        String apiUrl = commonProperties.getBackendUrl();
        if(ObjectUtil.isEmpty(apiUrl)) {
            throw new CommonException("后端域名地址未正确配置：snowy.config.common.backend-url为空");
        }
        if (BooleanUtil.isTrue(isDownloadAuth)){
            downloadUrl= apiUrl + "/dev/file/authDownload?id=" + fileId + "&token=";
        }else {
            // 公开文件使用带签名的 download 接口
            String sign = generateDownloadSign(fileId);
            downloadUrl= apiUrl + "/dev/file/download?id=" + fileId + "&sign=" + sign;
        }
        devFile.setDownloadPath(downloadUrl);

//        // 下载路径，注意：本地文件下载地址设置为下载接口地址 + 文件id
//        if(engine.equals(DevFileEngineTypeEnum.LOCAL.getValue())) {
//            String apiUrl = commonProperties.getBackendUrl();
//            if(ObjectUtil.isEmpty(apiUrl)) {
//                throw new CommonException("后端域名地址未正确配置：snowy.config.common.backend-url为空");
//            }
//            downloadUrl= apiUrl + "/dev/file/download?id=" + fileId;
//            devFile.setDownloadPath(downloadUrl);
//        } else {
//            // 阿里云、腾讯云、MINIO可以直接使用存储地址（公网）作为下载地址
//            downloadUrl= storageUrl;
//            devFile.setDownloadPath(devFile.getStoragePath());
//        }

        devFile.setIsDownloadAuth(isDownloadAuth);

        this.save(devFile);

        // 如果是返回id则返回文件id
        if(returnFileId) {
            return fileId;
        } else {
            // 否则返回下载地址
            return downloadUrl;
        }
    }

    /**
     * 生成文件的key，格式如 2021/10/11/1377109572375810050.docx
     *
     * @author xuyuxiang
     * @date 2022/4/22 15:58
     **/
    public String genFileKey(String fileId, MultipartFile file) {

        // 获取文件原始名称
        String originalFileName = file.getOriginalFilename();

        // 获取文件后缀
        String fileSuffix = FileUtil.getSuffix(originalFileName);

        // 生成文件的对象名称，格式如:1377109572375810050.docx
        String fileObjectName = fileId + StrUtil.DOT + fileSuffix;

        // 获取日期文件夹，格式如，2021/10/11/
        String dateFolderPath = DateUtil.thisYear() + StrUtil.SLASH +
                (DateUtil.thisMonth() + 1) + StrUtil.SLASH +
                DateUtil.thisDayOfMonth() + StrUtil.SLASH;

        // 返回
        return dateFolderPath + fileObjectName;
    }

    @Override
    public DevFile detail(DevFileIdParam devFileIdParam) {
        return this.queryEntity(devFileIdParam.getId());
    }

    @Override
    public List<DevFile> getFileListByUrlList(DevFileUrlListParam devFileUrlListParam) {
        LambdaQueryWrapper<DevFile> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        // 只查询部分字段
        lambdaQueryWrapper.select(DevFile::getId, DevFile::getSuffix, DevFile::getDownloadPath, DevFile::getName, DevFile::getThumbnail,
                        DevFile::getSizeKb, DevFile::getSizeInfo, DevFile::getObjName)
                .in(DevFile::getDownloadPath, devFileUrlListParam.getUrlList());
        return this.list(lambdaQueryWrapper);
    }

    @Override
    public DevFile queryEntity(String id) {
        DevFile devFile = this.getById(id);
        if(ObjectUtil.isEmpty(devFile)) {
            throw new CommonException("文件不存在，id值为：{}", id);
        }
        return devFile;
    }

    @Override
    public List<DevFile> getFileListByIds(List<String> ids) {
        return list(Wrappers.<DevFile>lambdaQuery().in(DevFile::getId,ids));
    }

    @Override
    public String registerExistingFile(String engine, String bucket, String objectKey, String fileName, Long sizeBytes) {
        if (StrUtil.hasBlank(objectKey, fileName)) {
            throw new CommonException("登记已存在对象时对象键与文件名不能为空");
        }
        if (ObjectUtil.isNull(sizeBytes) || sizeBytes < 0) {
            throw new CommonException("登记已存在对象时文件大小不能为空且不能为负数");
        }
        // 只登记不上传需要按引擎核对对象，目前只有RUSTFS提供了取对象大小的能力
        if (!DevFileEngineTypeEnum.RUSTFS.getValue().equals(engine)) {
            throw new CommonException("登记已存在对象暂只支持RUSTFS存储引擎，当前引擎：{}", engine);
        }
        // 下载地址依赖后端域名，先校验再写库
        String backendUrl = getBackendUrl();
        String defaultBucketName = DevFileRustFsUtil.getDefaultBucketName();
        String bucketName = StrUtil.blankToDefault(bucket, defaultBucketName);
        if (!bucketName.equals(defaultBucketName)) {
            throw new CommonException("对象所在桶（{}）与中台RUSTFS默认桶（{}）不一致", bucketName, defaultBucketName);
        }
        Long actualSize = DevFileRustFsUtil.getFileSize(bucketName, objectKey);
        if (ObjectUtil.isNull(actualSize)) {
            throw new CommonException("对象存储中不存在该对象：{}", objectKey);
        }
        if (!actualSize.equals(sizeBytes)) {
            throw new CommonException("对象实际大小（{}字节）与登记大小（{}字节）不一致", actualSize, sizeBytes);
        }
        String fileId = IdWorker.getIdStr();
        DevFile devFile = buildAuthDevFile(fileId, engine, bucketName, objectKey, fileName, sizeBytes,
                DevFileRustFsUtil.getFileAuthUrl(bucketName, objectKey), backendUrl);
        this.save(devFile);
        return fileId;
    }

    @Override
    public String uploadStreamReturnId(String engine, InputStream inputStream, String fileName, Long size) {
        if (ObjectUtil.isNull(inputStream)) {
            throw new CommonException("待存储的文件流不能为空");
        }
        // 无论成功失败都由本方法关闭文件流
        try {
            if (StrUtil.isBlank(fileName)) {
                throw new CommonException("待存储的文件名不能为空");
            }
            if (ObjectUtil.isNull(size) || size < 0) {
                throw new CommonException("待存储的文件大小不能为空且不能为负数");
            }
            // 引擎为空时与storageFile一致使用本地
            String engineValue = ObjectUtil.isEmpty(engine) ? DevFileEngineTypeEnum.LOCAL.getValue() : engine;
            // 下载地址依赖后端域名，先校验再写存储
            String backendUrl = getBackendUrl();
            String fileId = IdWorker.getIdStr();
            String fileKey = genFileKeyByName(fileId, fileName);
            String bucketName;
            String storageUrl;
            // 存储路径格式与storageFile一致
            if (engineValue.equals(DevFileEngineTypeEnum.LOCAL.getValue())) {
                bucketName = "defaultBucketName";
                storageUrl = DevFileLocalUtil.storageFileWithReturnUrl(bucketName, fileKey, inputStream);
            } else if (engineValue.equals(DevFileEngineTypeEnum.ALIYUN.getValue())) {
                // 按已知长度流式写入，对象设为私有，下载走后端按桶名与文件键经SDK读取
                bucketName = DevFileAliyunUtil.getDefaultBucketName();
                DevFileAliyunUtil.storageFile(bucketName, fileKey, inputStream, size);
                DevFileAliyunUtil.setFileAcl(bucketName, fileKey, DevFileBucketAuthEnum.PRIVATE);
                storageUrl = DevFileAliyunUtil.getFileAuthUrl(bucketName, fileKey);
            } else if (engineValue.equals(DevFileEngineTypeEnum.TENCENT.getValue())) {
                // 按已知长度流式写入，对象设为私有，下载走后端按桶名与文件键经SDK读取
                bucketName = DevFileTencentUtil.getDefaultBucketName();
                DevFileTencentUtil.storageFile(bucketName, fileKey, inputStream, size);
                DevFileTencentUtil.setFileAcl(bucketName, fileKey, DevFileBucketAuthEnum.PRIVATE);
                storageUrl = DevFileTencentUtil.getFileAuthUrl(bucketName, fileKey);
            } else if (engineValue.equals(DevFileEngineTypeEnum.MINIO.getValue())) {
                // 按已知长度流式写入；MINIO没有对象级权限，setFileAcl会覆盖整桶策略，这里不设公开可读，权限随桶策略
                bucketName = DevFileMinIoUtil.getDefaultBucketName();
                DevFileMinIoUtil.storageFile(bucketName, fileKey, inputStream, size);
                storageUrl = DevFileMinIoUtil.getFileAuthUrl(bucketName, fileKey);
            } else if (engineValue.equals(DevFileEngineTypeEnum.RUSTFS.getValue())) {
                // 按已知长度流式写入，对象保持私有，下载走后端按桶名与文件键读取
                bucketName = DevFileRustFsUtil.getDefaultBucketName();
                DevFileRustFsUtil.storageFile(bucketName, fileKey, inputStream, size);
                storageUrl = DevFileRustFsUtil.getFileAuthUrl(bucketName, fileKey);
            } else if (engineValue.equals(DevFileEngineTypeEnum.FTP.getValue())) {
                bucketName = DevFileFtpUtil.getDefaultBucketName();
                DevFileFtpUtil.storageFile(bucketName, fileKey, inputStream);
                storageUrl = DevFileFtpUtil.getFileAuthUrl(bucketName, fileKey);
            } else {
                throw new CommonException("不支持的文件引擎：{}", engineValue);
            }
            DevFile devFile = buildAuthDevFile(fileId, engineValue, bucketName, fileKey, fileName, size, storageUrl, backendUrl);
            this.save(devFile);
            return fileId;
        } finally {
            IoUtil.close(inputStream);
        }
    }

    @Override
    public void generateThumbnail(String fileId) {
        generateThumbnail(fileId, null);
    }

    @Override
    public void generateThumbnail(String fileId, String imageFormat) {
        DevFile devFile = this.getById(fileId);
        // 指定了图片格式（按文件头识别出的真实类型）时以它为准，否则按后缀判断
        String format = StrUtil.isNotBlank(imageFormat) ? imageFormat.toLowerCase() : devFile == null ? null : devFile.getSuffix();
        if (ObjectUtil.isNull(devFile) || StrUtil.isNotBlank(devFile.getThumbnail())
                || StrUtil.isBlank(format) || !isPic(format)) {
            return;
        }
        if (Convert.toLong(devFile.getSizeKb(), 0L) > THUMBNAIL_MAX_SIZE_KB) {
            return;
        }
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        writeFileToStream(devFile.getEngine(), devFile.getBucket(), devFile.getFileKey(), outputStream);
        BufferedImage image = readSubsampledImage(outputStream.toByteArray(), THUMBNAIL_SIZE);
        if (ObjectUtil.isNull(image)) {
            return;
        }
        String thumbnail = ImgUtil.toBase64DataUri(ImgUtil.scale(image, THUMBNAIL_SIZE, THUMBNAIL_SIZE, null), format);
        // 只在仍无缩略图时写入，不覆盖其他途径已生成的结果
        this.update(new LambdaUpdateWrapper<DevFile>().eq(DevFile::getId, fileId).isNull(DevFile::getThumbnail)
                .set(DevFile::getThumbnail, thumbnail));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String registerSharedFile(String sourceFileId, String targetEngine, String fileName, Long sizeBytes) {
        if (StrUtil.hasBlank(sourceFileId, targetEngine, fileName) || ObjectUtil.isNull(sizeBytes) || sizeBytes < 0) {
            return null;
        }
        // 与物理删除锁定同一源记录，避免核对对象存在后被并发删除
        DevFile source = baseMapper.selectIncludingDeleted(sourceFileId);
        // 只复用目标引擎里的对象，数据随默认引擎收敛，不跨引擎混用
        if (isDeleted(source) || !targetEngine.equals(source.getEngine()) || StrUtil.isBlank(source.getFileKey())) {
            return null;
        }
        JSONObject upload = reservation(source);
        if (ObjectUtil.isNotNull(upload) && !isUploadState(upload, DevFileUploadStateEnum.READY)) {
            return null;
        }
        Long actualSize;
        try {
            actualSize = this.getFileSize(source.getEngine(), source.getBucket(), source.getFileKey());
        } catch (Exception e) {
            log.warn(">>> 复用已有存储对象前核对失败，源文件id：{}，原因：{}", sourceFileId, e.getMessage());
            return null;
        }
        if (!sizeBytes.equals(actualSize)) {
            return null;
        }
        String fileId = IdWorker.getIdStr();
        DevFile devFile = buildAuthDevFile(fileId, source.getEngine(), source.getBucket(), source.getFileKey(), fileName,
                sizeBytes, source.getStoragePath(), getBackendUrl());
        // 内容相同缩略图也相同，图片直接沿用源记录的缩略图
        if (ObjectUtil.isNotEmpty(devFile.getSuffix()) && isPic(devFile.getSuffix())) {
            devFile.setThumbnail(source.getThumbnail());
        }
        devFile.setExtJson(JSONUtil.createObj().set(SHARED_FROM_KEY, sourceFileId).toString());
        if (!this.save(devFile)) {
            throw new CommonException("保存共享文件记录失败");
        }
        // 源记录标记已被复用，物理删除时据此加锁统计引用
        JSONObject sourceExt = StrUtil.isBlank(source.getExtJson()) ? JSONUtil.createObj() : JSONUtil.parseObj(source.getExtJson());
        if (!update(new LambdaUpdateWrapper<DevFile>().eq(DevFile::getId, sourceFileId)
                .set(DevFile::getExtJson, sourceExt.set(SHARED_KEY, true).toString()))) {
            throw new CommonException("更新源文件复用标记失败");
        }
        return fileId;
    }

    /**
     * 统计与本条记录共用同一存储对象的其他未删除记录数
     *
     * @author yubaoshan
     * @date 2026/10/14 16:00
     */
    private long countOtherReferences(DevFile devFile) {
        if (StrUtil.isBlank(devFile.getFileKey())) {
            return 0;
        }
        QueryWrapper<DevFile> queryWrapper = new QueryWrapper<DevFile>().checkSqlInjection();
        queryWrapper.lambda().eq(DevFile::getEngine, devFile.getEngine())
                .eq(DevFile::getFileKey, devFile.getFileKey())
                .ne(DevFile::getId, devFile.getId());
        if (ObjectUtil.isNull(devFile.getBucket())) {
            queryWrapper.lambda().isNull(DevFile::getBucket);
        } else {
            queryWrapper.lambda().eq(DevFile::getBucket, devFile.getBucket());
        }
        JSONObject ext = StrUtil.isBlank(devFile.getExtJson()) ? JSONUtil.createObj() : JSONUtil.parseObj(devFile.getExtJson());
        if (ext.containsKey(SHARED_KEY) || ext.containsKey(SHARED_FROM_KEY)) {
            // 复用过的文件使用当前读，避免外层事务的旧快照漏掉刚提交的复用记录
            queryWrapper.select("ID").last("FOR UPDATE");
            return this.list(queryWrapper).size();
        }
        return this.count(queryWrapper);
    }

    /**
     * 按目标边长抽样解码图片，内存只占缩小后的尺寸，没有对应解码器时返回null
     *
     * @author yubaoshan
     * @date 2026/10/14 15:00
     */
    private static BufferedImage readSubsampledImage(byte[] bytes, int targetSize) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ObjectUtil.isNull(input) ? null : ImageIO.getImageReaders(input);
            if (ObjectUtil.isNull(readers) || !readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                // 抽样后短边仍保留目标边长的两倍以上，缩放后缩略图不糊
                int step = Math.max(1, Math.min(reader.getWidth(0), reader.getHeight(0)) / (targetSize * 2));
                ImageReadParam readParam = reader.getDefaultReadParam();
                readParam.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, readParam);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new CommonException("解码图片失败：{}", e.getMessage());
        }
    }

    @Override
    public Long getFileSize(String engine, String bucket, String fileKey) {
        DevFileEngineTypeEnum engineType = resolveEngineType(engine, bucket, fileKey);
        switch (engineType) {
            case LOCAL:
                return DevFileLocalUtil.getFileSize(bucket, fileKey);
            case ALIYUN:
                return DevFileAliyunUtil.getFileSize(bucket, fileKey);
            case TENCENT:
                return DevFileTencentUtil.getFileSize(bucket, fileKey);
            case MINIO:
                return DevFileMinIoUtil.getFileSize(bucket, fileKey);
            case RUSTFS:
                return DevFileRustFsUtil.getFileSize(bucket, fileKey);
            case FTP:
                return DevFileFtpUtil.getFileSize(bucket, fileKey);
            default:
                throw new CommonException("不支持的存储引擎：{}", engine);
        }
    }

    @Override
    public void writeFileToStream(String engine, String bucket, String fileKey, OutputStream outputStream) {
        DevFileEngineTypeEnum engineType = resolveEngineType(engine, bucket, fileKey);
        if (ObjectUtil.isNull(outputStream)) {
            throw new CommonException("待写入的输出流不能为空");
        }
        switch (engineType) {
            case LOCAL:
                DevFileLocalUtil.writeFileToStream(bucket, fileKey, outputStream);
                break;
            case ALIYUN:
                DevFileAliyunUtil.writeFileToStream(bucket, fileKey, outputStream);
                break;
            case TENCENT:
                DevFileTencentUtil.writeFileToStream(bucket, fileKey, outputStream);
                break;
            case MINIO:
                DevFileMinIoUtil.writeFileToStream(bucket, fileKey, outputStream);
                break;
            case RUSTFS:
                DevFileRustFsUtil.writeFileToStream(bucket, fileKey, outputStream);
                break;
            case FTP:
                DevFileFtpUtil.writeFileToStream(bucket, fileKey, outputStream);
                break;
            default:
                throw new CommonException("不支持的存储引擎：{}", engine);
        }
    }

    @Override
    public byte[] readFileHead(String engine, String bucket, String fileKey, int maxBytes) {
        // RUSTFS未指定桶时取默认桶，与登记已存在对象的口径一致
        if (DevFileEngineTypeEnum.RUSTFS.getValue().equalsIgnoreCase(engine) && StrUtil.isBlank(bucket)) {
            bucket = DevFileRustFsUtil.getDefaultBucketName();
        }
        DevFileEngineTypeEnum engineType = resolveEngineType(engine, bucket, fileKey);
        int limit = Math.max(1, maxBytes);
        if (DevFileEngineTypeEnum.RUSTFS == engineType) {
            return DevFileRustFsUtil.readFileHead(bucket, fileKey, limit);
        }
        if (DevFileEngineTypeEnum.LOCAL == engineType) {
            File file = DevFileLocalUtil.getFileByBucketNameAndKey(bucket, fileKey);
            try (InputStream inputStream = FileUtil.getInputStream(file)) {
                return DevFileRustFsUtil.readAtMost(inputStream, limit);
            } catch (IOException e) {
                throw new CommonException("读取本地文件头失败：{}", e.getMessage());
            }
        }
        // 其他引擎没有范围读取封装，边读边收，收满上限后中断读取
        HeadCollectOutputStream outputStream = new HeadCollectOutputStream(limit);
        try {
            writeFileToStream(engine, bucket, fileKey, outputStream);
        } catch (Exception e) {
            if (!outputStream.isFull()) {
                throw e;
            }
        }
        return outputStream.toByteArray();
    }

    @Override
    public JSONObject initMultipartUpload(String engine, String fileName) {
        // 只有RUSTFS接了原生分片，其他引擎由调用方本地暂存分片后整体写入
        if (!DevFileEngineTypeEnum.RUSTFS.getValue().equalsIgnoreCase(engine)) {
            return null;
        }
        if (StrUtil.isBlank(fileName)) {
            throw new CommonException("待上传的文件名不能为空");
        }
        // 下载地址依赖后端域名，先校验再发起分片
        getBackendUrl();
        String bucketName = DevFileRustFsUtil.getDefaultBucketName();
        String fileKey = genFileKeyByName(IdWorker.getIdStr(), fileName);
        String uploadId = DevFileRustFsUtil.createMultipartUpload(bucketName, fileKey);
        return JSONUtil.createObj().set("engine", DevFileEngineTypeEnum.RUSTFS.getValue()).set("bucket", bucketName)
                .set("fileKey", fileKey).set("uploadId", uploadId);
    }

    @Override
    public String uploadMultipartPart(String engine, String bucket, String fileKey, String uploadId, int partNumber,
                                      InputStream inputStream, long size) {
        checkMultipartEngine(engine, bucket, fileKey, uploadId);
        if (partNumber < 1 || partNumber > 10000) {
            throw new CommonException("分片序号须在1到10000之间：{}", partNumber);
        }
        return DevFileRustFsUtil.uploadPart(bucket, fileKey, uploadId, partNumber, inputStream, size);
    }

    @Override
    public String completeMultipartUpload(String engine, String bucket, String fileKey, String uploadId, int partTotal,
                                          String fileName, Long sizeBytes) {
        checkMultipartEngine(engine, bucket, fileKey, uploadId);
        if (StrUtil.isBlank(fileName) || ObjectUtil.isNull(sizeBytes) || sizeBytes < 0) {
            throw new CommonException("合并分片时文件名与文件大小不能为空");
        }
        String backendUrl = getBackendUrl();
        DevFileRustFsUtil.completeMultipartUpload(bucket, fileKey, uploadId, partTotal);
        Long actualSize = DevFileRustFsUtil.getFileSize(bucket, fileKey);
        if (!sizeBytes.equals(actualSize)) {
            // 合并结果与声明大小不符时删掉对象，不留下无记录的孤立对象
            DevFileRustFsUtil.deleteFile(bucket, fileKey);
            throw new CommonException("合并后的文件大小（{}字节）与声明大小（{}字节）不一致", actualSize, sizeBytes);
        }
        String fileId = IdWorker.getIdStr();
        DevFile devFile = buildAuthDevFile(fileId, DevFileEngineTypeEnum.RUSTFS.getValue(), bucket, fileKey, fileName, sizeBytes,
                DevFileRustFsUtil.getFileAuthUrl(bucket, fileKey), backendUrl);
        this.save(devFile);
        return fileId;
    }

    @Override
    public void abortMultipartUpload(String engine, String bucket, String fileKey, String uploadId) {
        checkMultipartEngine(engine, bucket, fileKey, uploadId);
        DevFileRustFsUtil.abortMultipartUpload(bucket, fileKey, uploadId);
    }

    @Override
    public JSONObject getObjectLockInfo(String engine, String bucket) {
        JSONObject result;
        if (DevFileEngineTypeEnum.RUSTFS.getValue().equalsIgnoreCase(engine)) {
            result = DevFileRustFsUtil.getBucketObjectLock(bucket);
        } else if (DevFileEngineTypeEnum.MINIO.getValue().equalsIgnoreCase(engine)) {
            result = DevFileMinIoUtil.getBucketObjectLock(bucket);
        } else {
            return JSONUtil.createObj().set("engine", engine).set("bucket", bucket).set("supported", false).set("lockEnabled", false);
        }
        return result.set("engine", engine.toUpperCase()).set("supported", true);
    }

    @Override
    public int setObjectLegalHold(String engine, String bucket, String fileKey, boolean on) {
        if (StrUtil.hasBlank(bucket, fileKey)) {
            throw new CommonException("设置法律保留时桶与文件键不能为空");
        }
        if (DevFileEngineTypeEnum.RUSTFS.getValue().equalsIgnoreCase(engine)) {
            return DevFileRustFsUtil.setLegalHold(bucket, fileKey, on);
        }
        if (DevFileEngineTypeEnum.MINIO.getValue().equalsIgnoreCase(engine)) {
            return DevFileMinIoUtil.setLegalHold(bucket, fileKey, on);
        }
        throw new CommonException("存储引擎{}不支持对象锁", engine);
    }

    @Override
    public int setObjectRetention(String engine, String bucket, String fileKey, Date retainUntil) {
        if (StrUtil.hasBlank(bucket, fileKey)) {
            throw new CommonException("设置保留期时桶与文件键不能为空");
        }
        if (DevFileEngineTypeEnum.RUSTFS.getValue().equalsIgnoreCase(engine)) {
            return DevFileRustFsUtil.setGovernanceRetention(bucket, fileKey, retainUntil);
        }
        if (DevFileEngineTypeEnum.MINIO.getValue().equalsIgnoreCase(engine)) {
            return DevFileMinIoUtil.setGovernanceRetention(bucket, fileKey, retainUntil);
        }
        throw new CommonException("存储引擎{}不支持对象锁", engine);
    }

    @Override
    public int deleteAbsoluteAllVersions(String id, boolean bypassGovernance) {
        DevFile devFile = this.getByIdIncludeDeleted(id);
        if (ObjectUtil.isEmpty(devFile)) {
            throw new CommonException("文件不存在，id值为：{}", id);
        }
        checkDeleteGuard(List.of(devFile.getId()), true);
        String engine = devFile.getEngine();
        boolean versionedEngine = DevFileEngineTypeEnum.RUSTFS.getValue().equals(engine) || DevFileEngineTypeEnum.MINIO.getValue().equals(engine);
        // 其他引擎没有对象版本，按原物理删除处理
        if (!versionedEngine) {
            deleteStorageAndRecord(devFile);
            return 1;
        }
        // 其他记录仍共用该存储对象，或记录没有文件键时只删本条记录
        if (countOtherReferences(devFile) > 0 || StrUtil.isBlank(devFile.getFileKey())) {
            this.baseMapper.deleteAbsoluteById(devFile.getId());
            return 0;
        }
        int deleted = DevFileEngineTypeEnum.RUSTFS.getValue().equals(engine)
                ? DevFileRustFsUtil.deleteAllVersions(devFile.getBucket(), devFile.getFileKey(), bypassGovernance)
                : DevFileMinIoUtil.deleteAllVersions(devFile.getBucket(), devFile.getFileKey(), bypassGovernance);
        this.baseMapper.deleteAbsoluteById(devFile.getId());
        return deleted;
    }

    @Override
    public DevFile getByIdIncludeDeleted(String id) {
        return StrUtil.isBlank(id) ? null : this.baseMapper.selectByIdIncludeDeleted(id);
    }

    /**
     * 校验原生分片的引擎与定位信息，目前只支持RUSTFS
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    private static void checkMultipartEngine(String engine, String bucket, String fileKey, String uploadId) {
        if (!DevFileEngineTypeEnum.RUSTFS.getValue().equalsIgnoreCase(engine)) {
            throw new CommonException("原生分片上传暂只支持RUSTFS存储引擎，当前引擎：{}", engine);
        }
        if (StrUtil.hasBlank(bucket, fileKey, uploadId)) {
            throw new CommonException("分片上传的桶、文件键与上传ID不能为空");
        }
    }

    /**
     * 只收前若干字节的输出流，收满后抛异常让上游停止读取
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    private static class HeadCollectOutputStream extends OutputStream {

        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        private final int limit;

        HeadCollectOutputStream(int limit) {
            this.limit = limit;
        }

        @Override
        public void write(int b) throws IOException {
            write(new byte[]{(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int off, int len) throws IOException {
            int remain = limit - buffer.size();
            if (remain > 0) {
                buffer.write(bytes, off, Math.min(remain, len));
            }
            if (buffer.size() >= limit) {
                throw new IOException("已读满文件头");
            }
        }

        boolean isFull() {
            return buffer.size() >= limit;
        }

        byte[] toByteArray() {
            return buffer.toByteArray();
        }
    }

    /**
     * 依次调用其他插件的删除守卫，任一守卫不允许时抛出异常，没有守卫时放行
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    private void checkDeleteGuard(List<String> devFileIdList, boolean absolute) {
        if (CollUtil.isEmpty(devFileIdList)) {
            return;
        }
        for (DevFileDeleteGuardApi guard : SpringUtil.getBeansOfType(DevFileDeleteGuardApi.class).values()) {
            guard.checkDelete(devFileIdList, absolute);
        }
    }

    /**
     * 校验文件存储信息完整，并按引擎值忽略大小写匹配存储引擎枚举
     *
     * @author yubaoshan
     * @date 2026/10/13 23:50
     */
    private DevFileEngineTypeEnum resolveEngineType(String engine, String bucket, String fileKey) {
        if (StrUtil.isEmpty(engine) || StrUtil.isEmpty(bucket) || StrUtil.isEmpty(fileKey)) {
            throw new CommonException("文件存储信息不完整");
        }
        return Arrays.stream(DevFileEngineTypeEnum.values())
                .filter(item -> item.getValue().equalsIgnoreCase(engine))
                .findFirst()
                .orElseThrow(() -> new CommonException("不支持的存储引擎：{}", engine));
    }

    /**
     * 组装需鉴权下载的底座文件记录，字段口径与storageFile一致，不生成缩略图
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    private DevFile buildAuthDevFile(String fileId, String engine, String bucketName, String fileKey, String fileName,
                                     long size, String storageUrl, String backendUrl) {
        DevFile devFile = new DevFile();
        devFile.setId(fileId);
        devFile.setEngine(engine);
        devFile.setBucket(bucketName);
        devFile.setFileKey(fileKey);
        devFile.setName(fileName);
        String suffix = ObjectUtil.isNotEmpty(fileName) ? StrUtil.subAfter(fileName, StrUtil.DOT, true) : null;
        devFile.setSuffix(suffix);
        devFile.setSizeKb(Convert.toStr(NumberUtil.div(new BigDecimal(size), BigDecimal.valueOf(1024))
                .setScale(0, RoundingMode.HALF_UP)));
        devFile.setSizeInfo(FileUtil.readableFileSize(size));
        devFile.setObjName(ObjectUtil.isNotEmpty(suffix) ? fileId + StrUtil.DOT + suffix : null);
        devFile.setStoragePath(storageUrl);
        devFile.setDownloadPath(backendUrl + "/dev/file/authDownload?id=" + fileId + "&token=");
        devFile.setIsDownloadAuth(true);
        return devFile;
    }

    /**
     * 组装预留上传的文件记录，按权限生成授权或签名下载地址
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    private DevFile buildStreamDevFile(String fileId, String engine, String bucketName, String fileKey, String fileName,
                                       long size, String storageUrl, String backendUrl, boolean isDownloadAuth) {
        DevFile devFile = buildAuthDevFile(fileId, engine, bucketName, fileKey, fileName, size, storageUrl, backendUrl);
        if (!isDownloadAuth) {
            devFile.setDownloadPath(backendUrl + "/dev/file/download?id=" + fileId
                    + "&sign=" + URLEncoder.encode(generateDownloadSign(fileId), StandardCharsets.UTF_8));
            devFile.setIsDownloadAuth(false);
        }
        return devFile;
    }

    /**
     * 获取后端域名地址，未配置时报错
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    private String getBackendUrl() {
        String apiUrl = commonProperties.getBackendUrl();
        if (ObjectUtil.isEmpty(apiUrl)) {
            throw new CommonException("后端域名地址未正确配置：snowy.config.common.backend-url为空");
        }
        return apiUrl;
    }

    /**
     * 按文件名生成文件的key，格式与genFileKey一致，如 2021/10/11/1377109572375810050.docx
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    private String genFileKeyByName(String fileId, String fileName) {
        String fileObjectName = fileId + StrUtil.DOT + FileUtil.getSuffix(fileName);
        String dateFolderPath = DateUtil.thisYear() + StrUtil.SLASH +
                (DateUtil.thisMonth() + 1) + StrUtil.SLASH +
                DateUtil.thisDayOfMonth() + StrUtil.SLASH;
        return dateFolderPath + fileObjectName;
    }

    /**
     * 根据文件后缀判断是否图片
     *
     * @author xuyuxiang
     * @date 2020/7/6 15:31
     */
    private static boolean isPic(String fileSuffix) {
        fileSuffix = fileSuffix.toLowerCase();
        return ImgUtil.IMAGE_TYPE_GIF.equals(fileSuffix)
                || ImgUtil.IMAGE_TYPE_JPG.equals(fileSuffix)
                || ImgUtil.IMAGE_TYPE_JPEG.equals(fileSuffix)
                || ImgUtil.IMAGE_TYPE_BMP.equals(fileSuffix)
                || ImgUtil.IMAGE_TYPE_PNG.equals(fileSuffix)
                || ImgUtil.IMAGE_TYPE_PSD.equals(fileSuffix);
    }

    /**
     * 生成文件下载签名
     *
     * @param fileId 文件ID
     * @return 签名字符串
     */
    private String generateDownloadSign(String fileId) {
        HMac hmac = SecureUtil.hmac(HmacAlgorithm.HmacSHA256, FILE_DOWNLOAD_SIGN_SECRET);
        String sign = hmac.digestHex(fileId);
        return cn.hutool.core.codec.Base64.encode(sign);
    }

    /**
     * 验证文件下载签名
     *
     * @param fileId 文件ID
     * @param sign 签名字符串
     * @return 是否有效
     */
    public boolean verifyDownloadSign(String fileId, String sign) {
        if (StrUtil.isEmpty(sign)) {
            return false;
        }
        try {
            String decoded = cn.hutool.core.codec.Base64.decodeStr(sign);
            HMac hmac = SecureUtil.hmac(HmacAlgorithm.HmacSHA256, FILE_DOWNLOAD_SIGN_SECRET);
            String expectedSign = hmac.digestHex(fileId);
            return expectedSign.equals(decoded);
        } catch (Exception e) {
            log.error("验证文件下载签名异常，fileId: {}", fileId, e);
            return false;
        }
    }

    /**
     * 验证文件后缀名
     *
     * @param file 上传的文件
     * @param allowedExtensions 允许的后缀列表（不含点号，如：jpg, png）
     */
    private void validateFileExtension(MultipartFile file, List<String> allowedExtensions) {
        if (file == null || file.isEmpty()) {
            throw new CommonException("上传文件不能为空");
        }

        String originalFileName = file.getOriginalFilename();
        if (StrUtil.isEmpty(originalFileName)) {
            throw new CommonException("文件名不能为空");
        }

        // 获取文件后缀（小写）
        String fileSuffix = FileUtil.getSuffix(originalFileName).toLowerCase();
        if (StrUtil.isEmpty(fileSuffix)) {
            throw new CommonException("文件必须有后缀名");
        }

        // 校验后缀是否在白名单中
        if (CollUtil.isEmpty(allowedExtensions) || !allowedExtensions.contains(fileSuffix)) {
            throw new CommonException("不允许上传该文件类型，仅支持：{}",
                CollUtil.isEmpty(allowedExtensions) ? "无" : String.join("、", allowedExtensions));
        }
    }
}
