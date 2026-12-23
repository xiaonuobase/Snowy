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
package vip.xiaonuo.dev.api;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Date;
import java.util.List;

/**
 * 文件API接口，可参考vip.xiaonuo.dev.core.util.file包下的工具类扩展更多需要的方法
 *
 * @author xuyuxiang
 * @date 2022/6/22 15:21
 **/
public interface DevFileApi {

    /**
     * 预留上传文件
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    String prepareDynamicUpload(String fileName, Long size, String ownerId);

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
    String prepareDynamicUpload(String fileName, Long size, String ownerId, boolean isDownloadAuth);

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
     * 动态上传文件返回id（使用系统配置的默认文件引擎）
     *
     * @author xuyuxiang
     * @date 2021/10/13 14:01
     **/
    String uploadDynamicReturnId(MultipartFile file);

    /**
     * 动态上传文件返回url（使用系统配置的默认文件引擎）
     *
     * @author xuyuxiang
     * @date 2021/10/13 14:01
     **/
    String uploadDynamicReturnUrl(MultipartFile file);

    /* =========本地文件========= */

    /**
     * 上传文件返回Url
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnUrlLocal(MultipartFile file);

    /**
     * 上传文件返回Id
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnIdLocal(MultipartFile file);

    /* =========阿里云文件========= */

    /**
     * 上传文件返回Url
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnUrlAliyun(MultipartFile file);

    /**
     * 上传文件返回Id
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnIdAliyun(MultipartFile file);

    /* =========腾讯云件========= */

    /**
     * 上传文件返回Url
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnUrlTencent(MultipartFile file);

    /**
     * 上传文件返回Id
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnIdTencent(MultipartFile file);

    /* =========MINIO件========= */

    /**
     * 上传文件返回Url
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnUrlMinio(MultipartFile file);

    /**
     * 上传文件返回Id
     *
     * @param file 文件
     * @author xuyuxiang
     * @date 2022/6/22 17:44
     **/
    String storageFileWithReturnIdMinio(MultipartFile file);

    /* =========RUSTFS文件========= */

    /**
     * RUSTFS上传文件返回Url
     *
     * @author yubaoshan
     * @date 2026/10/13 10:00
     **/
    String storageFileWithReturnUrlRustfs(MultipartFile file);

    /**
     * RUSTFS上传文件返回Id
     *
     * @author yubaoshan
     * @date 2026/10/13 10:00
     **/
    String storageFileWithReturnIdRustfs(MultipartFile file);

    /* =========FTP文件========= */

    /**
     * 上传文件返回Url
     *
     * @param file 文件
     * @author lilang
     * @date 2026/06/30
     **/
    String storageFileWithReturnUrlFtp(MultipartFile file);

    /**
     * 上传文件返回Id
     *
     * @param file 文件
     * @author lilang
     * @date 2026/06/30
     **/
    String storageFileWithReturnIdFtp(MultipartFile file);

    /**
     * 通过文件id查询文件详情
     *
     * @author chengchuanyao
     * @date 2024/7/26 16:10
     */
    JSONObject getFileInfoById(String id);


    /**
     * 根据文件id物理删除文件
     *
     * @author xuyuxiang
     * @date 2022/8/4 10:36
     **/
    void deleteAbsoluteById(String id);

    /**
     * 根据文件ids获得文件列表
     *
     * @author yubaoshan
     * @date 2025/8/25 21:18
     */
    JSONArray getFileListByIds(List<String> ids);

    /**
     * 根据配置的存储类型，返回不同的URL
     *
     * @author yubaoshan
     * @date 2025/8/25 21:18
     */
    String storageFileWithReturnUrlOss(MultipartFile file);

    /**
     * 根据存储引擎、桶名和文件键读取文件字节数组
     *
     * @param engine 存储引擎（LOCAL/ALIYUN/TENCENT/MINIO/RUSTFS/FTP）
     * @param bucket 桶名
     * @param fileKey 文件键
     * @return 文件字节数组
     * @author xuyuxiang
     * @date 2026/09/17 22:00
     */
    byte[] getFileBytes(String engine, String bucket, String fileKey);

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
     * 登记对象存储中已存在的对象为底座文件（只登记不上传，暂只支持RUSTFS，桶为空取默认桶），下载需鉴权，返回文件id
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    String registerExistingFileReturnId(String engine, String bucket, String objectKey, String fileName, Long sizeBytes);

    /**
     * 按流存储文件（不整读进内存，引擎为空用系统默认引擎），下载需鉴权，返回文件id
     *
     * @author yubaoshan
     * @date 2026/10/13 14:00
     */
    String storageStreamReturnId(String engine, InputStream inputStream, String fileName, Long size);

    /**
     * 为没有缩略图的图片底座文件补生成缩略图（从存储读回后压缩），非图片、已有缩略图或文件过大时跳过
     *
     * @author yubaoshan
     * @date 2026/10/14 15:00
     */
    void generateThumbnail(String fileId);

    /**
     * 按内容复用已有存储对象登记一条新的底座文件记录（引擎为空用系统默认引擎），对象不在目标引擎或大小不符时返回null
     *
     * @author yubaoshan
     * @date 2026/10/14 16:00
     */
    String registerSharedFileReturnId(String sourceFileId, String targetEngine, String fileName, Long sizeBytes);

    /**
     * 查询底座文件的存储对象是否已在服务端加密（目前只认RUSTFS的SSE），其他引擎、文件不存在或查询失败返回false
     *
     * @author yubaoshan
     * @date 2026/10/25 10:00
     */
    boolean isFileEncrypted(String fileId);

    /**
     * 按存储引擎、桶名和文件键读取文件开头最多maxBytes个字节，文件不存在时报错
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    byte[] readFileHead(String engine, String bucket, String fileKey, int maxBytes);

    /**
     * 按指定图片格式为底座文件补生成缩略图，格式为空时按后缀判断
     *
     * @author yubaoshan
     * @date 2026/10/25 16:00
     */
    void generateThumbnail(String fileId, String imageFormat);

    /**
     * 按引擎发起原生分片上传（引擎为空用系统默认引擎），返回engine、bucket、fileKey、uploadId，引擎不支持原生分片时返回null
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
     * 按服务端已收到的分片合并对象并登记为底座文件（下载需鉴权），分片不全或合并后大小不符时报错，返回文件id
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    String completeMultipartUploadReturnId(String engine, String bucket, String fileKey, String uploadId, int partTotal, String fileName, Long sizeBytes);

    /**
     * 中止原生分片上传并丢弃已传分片，上传ID已不存在时忽略
     *
     * @author yubaoshan
     * @date 2026/10/25 20:00
     */
    void abortMultipartUpload(String engine, String bucket, String fileKey, String uploadId);

    /**
     * 查询存储桶的对象锁与版本控制（返回supported、lockEnabled、versioning等），只支持RUSTFS与MINIO，桶为空取默认桶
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
     * 物理删除底座文件并彻底删除存储对象的全部版本（解除法律保留，可带绕过保留期），其他记录共用对象时只删记录，返回删除的版本数
     *
     * @author yubaoshan
     * @date 2026/10/25 22:00
     */
    int deleteAbsoluteAllVersionsById(String id, boolean bypassGovernance);

    /**
     * 通过文件id查询文件详情（含已逻辑删除的），没有返回空对象
     *
     * @author yubaoshan
     * @date 2026/10/26 14:00
     */
    JSONObject getFileInfoByIdIncludeDeleted(String id);

    /**
     * 把字节写入RUSTFS指定桶和键，不登记文件记录
     *
     * @author yubaoshan
     * @date 2026/12/02 21:00
     */
    void storageRustFsFile(String bucket, String key, byte[] bytes);

    /**
     * 按前缀删除RUSTFS对象，返回删除数
     *
     * @author yubaoshan
     * @date 2026/12/02 21:00
     */
    int deleteRustFsByPrefix(String bucket, String prefix);
}
