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
package vip.xiaonuo.dev.modular.file.service;

import cn.hutool.json.JSONObject;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import vip.xiaonuo.dev.modular.file.entity.DevFile;
import vip.xiaonuo.dev.modular.file.param.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Date;
import java.util.List;

/**
 * 文件Service接口
 *
 * @author xuyuxiang
 * @date 2022/2/23 18:27
 **/
public interface DevFileService extends IService<DevFile> {

    /**
     * 预留上传文件
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    String prepareUpload(String engine, String fileName, Long size, String ownerId);

    /**
     * 校验文件是否属于指定用户
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    boolean isFileOwnedBy(String fileId, String ownerId);

    /**
     * 写入预留文件并绑定为原文件的派生文件
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    void writePreparedDerivedUpload(String fileId, MultipartFile file, String parentFileId);

    /**
     * 预留上传文件并指定是否鉴权下载
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    String prepareUpload(String engine, String fileName, Long size, String ownerId, boolean isDownloadAuth);

    /**
     * 写入预留文件，须在业务事务内调用
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    void writePreparedUpload(String fileId, MultipartFile file);

    /**
     * 回收未提交的预留文件，返回等待、保留或已删除状态
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    String cleanupPreparedUpload(String fileId);

    /**
     * MultipartFile文件上传，返回文件id
     *
     * @author xuyuxiang
     * @date 2022/4/22 15:53
     **/
    String uploadReturnId(String engine, MultipartFile file);

    /**
     * MultipartFile文件上传，返回文件id（带后缀校验）
     *
     * @author xuyuxiang
     * @date 2025/6/26 15:53
     **/
    String uploadReturnIdWithValidation(String engine, MultipartFile file, List<String> allowedExtensions);

    /**
     * MultipartFile文件上传，返回文件Url
     *
     * @author xuyuxiang
     * @date 2022/4/22 15:53
     **/
    String uploadReturnUrl(String engine, MultipartFile file);

    /**
     * MultipartFile文件上传，返回文件Url（带后缀校验）
     *
     * @author xuyuxiang
     * @date 2025/6/26 15:53
     **/
    String uploadReturnUrlWithValidation(String engine, MultipartFile file, List<String> allowedExtensions);

    /**
     * 文件分页列表接口
     *
     * @author xuyuxiang
     * @date 2022/6/21 15:44
     **/
    Page<DevFile> page(DevFilePageParam devFilePageParam);

    /**
     * 文件列表接口
     *
     * @author xuyuxiang
     * @date 2022/6/21 15:44
     **/
    List<DevFile> list(DevFileListParam devFileListParam);

    /**
     * 下载文件
     *
     * @author xuyuxiang
     * @date 2022/6/21 15:44
     **/
    void download(DevFileDownloadParam devFileDownloadParam, HttpServletResponse response) throws IOException;


    /**
     * 授权下载文件
     *
     * @author xuyuxiang
     * @date 2022/6/21 15:44
     **/
    void authDownload(DevFileIdParam devFileIdParam, HttpServletResponse response) throws IOException;


    /**
     * 删除文件
     *
     * @author xuyuxiang
     * @date 2022/8/4 10:36
     **/
    void delete(List<DevFileIdParam> devFileIdParamList);

    /**
     * 物理删除文件
     *
     * @author xuyuxiang
     * @date 2022/8/4 10:36
     **/
    void deleteAbsolute(DevFileIdParam devFileIdParam);

    /**
     * 获取文件详情
     *
     * @author xuyuxiang
     * @date 2022/4/24 21:18
     */
    DevFile detail(DevFileIdParam devFileIdParam);

    /**
     * 根据文件url集合获取文件集合
     *
     * @author yubaoshan
     * @date 2024/6/9 23:52
     **/
    List<DevFile> getFileListByUrlList(DevFileUrlListParam devFileUrlListParam);

    /**
     * 获取文件详情
     *
     * @author xuyuxiang
     * @date 2022/4/24 21:18
     */
    DevFile queryEntity(String id);

    /**
     * 根据文件ids获得文件列表
     *
     * @author yubaoshan
     * @date 2025/8/25 21:18
     */
    List<DevFile> getFileListByIds(List<String> ids);

    /**
     * 登记对象存储中已存在的对象为底座文件（只登记不上传），校验桶、对象存在与大小，返回文件id
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    String registerExistingFile(String engine, String bucket, String objectKey, String fileName, Long sizeBytes);

    /**
     * 按流存储文件（不整读进内存），下载需鉴权，返回文件id
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    String uploadStreamReturnId(String engine, InputStream inputStream, String fileName, Long size);

    /**
     * 为没有缩略图的图片文件补生成缩略图，非图片、已有缩略图或文件过大时跳过
     *
     * @author yubaoshan
     * @date 2026/10/14 15:00
     */
    void generateThumbnail(String fileId);

    /**
     * 按指定图片格式补生成缩略图，格式为空时按后缀判断，用于后缀与真实类型不一致的图片
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    void generateThumbnail(String fileId, String imageFormat);

    /**
     * 根据存储引擎、桶名和文件键读取文件开头最多maxBytes个字节，对象存储按范围读取
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    byte[] readFileHead(String engine, String bucket, String fileKey, int maxBytes);

    /**
     * 新建一条底座文件记录指向源记录的同一存储对象（名称用新的），源对象不在目标引擎或大小不符时返回null
     *
     * @author yubaoshan
     * @date 2026/10/14 16:00
     */
    String registerSharedFile(String sourceFileId, String targetEngine, String fileName, Long sizeBytes);

    /**
     * 根据存储引擎、桶名和文件键读取文件实际字节数，文件不存在返回null
     *
     * @author yubaoshan
     * @date 2026/10/13 23:50
     */
    Long getFileSize(String engine, String bucket, String fileKey);

    /**
     * 根据存储引擎、桶名和文件键把文件边读边写入输出流（不整读进内存，不关闭输出流）
     *
     * @author yubaoshan
     * @date 2026/10/13 23:50
     */
    void writeFileToStream(String engine, String bucket, String fileKey, OutputStream outputStream);

    /**
     * 按引擎发起原生分片上传，返回engine、bucket、fileKey、uploadId，引擎不支持原生分片时返回null
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    JSONObject initMultipartUpload(String engine, String fileName);

    /**
     * 按已知长度上传一个原生分片，不关闭输入流，返回分片ETag
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    String uploadMultipartPart(String engine, String bucket, String fileKey, String uploadId, int partNumber, InputStream inputStream, long size);

    /**
     * 合并原生分片并登记为需鉴权下载的底座文件，返回文件id
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    String completeMultipartUpload(String engine, String bucket, String fileKey, String uploadId, int partTotal, String fileName, Long sizeBytes);

    /**
     * 中止原生分片上传，上传ID已不存在时忽略
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    void abortMultipartUpload(String engine, String bucket, String fileKey, String uploadId);

    /**
     * 查询存储桶的对象锁与版本控制，只支持RUSTFS与MINIO，桶为空取默认桶，其他引擎返回supported为false
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    JSONObject getObjectLockInfo(String engine, String bucket);

    /**
     * 给存储对象全部版本设置或解除法律保留，只支持RUSTFS与MINIO，返回处理的版本数
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    int setObjectLegalHold(String engine, String bucket, String fileKey, boolean on);

    /**
     * 按GOVERNANCE模式设置存储对象全部版本的保留期，到期时间为空时清除，只支持RUSTFS与MINIO，返回改动的版本数
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    int setObjectRetention(String engine, String bucket, String fileKey, Date retainUntil);

    /**
     * 物理删除底座文件并彻底删除存储对象的全部版本，其他记录仍共用该对象时只删记录，返回删除的对象版本数
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    int deleteAbsoluteAllVersions(String id, boolean bypassGovernance);

    /**
     * 按主键取文件记录（含已逻辑删除的），没有返回null
     *
     * @author yubaoshan
     * @date 2026/10/26 14:00
     */
    DevFile getByIdIncludeDeleted(String id);
}
