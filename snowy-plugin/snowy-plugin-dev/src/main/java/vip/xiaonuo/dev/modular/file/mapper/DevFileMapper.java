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
package vip.xiaonuo.dev.modular.file.mapper;

import vip.xiaonuo.common.mapper.CommonDeleteAbsoluteMapper;
import vip.xiaonuo.dev.modular.file.entity.DevFile;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;

/**
 * 文件Mapper接口
 *
 * @author xuyuxiang
 * @date 2022/2/23 18:40
 **/
public interface DevFileMapper extends CommonDeleteAbsoluteMapper<DevFile> {

    /**
     * 查询文件并锁定，包含已逻辑删除的记录
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    @Select("SELECT * FROM DEV_FILE WHERE ID = #{id} FOR UPDATE")
    DevFile selectIncludingDeleted(@Param("id") String id);

    /**
     * 限时锁定待回收的预留文件，超过2秒未获得锁时抛出异常
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    @Options(timeout = 2)
    @Select("SELECT * FROM DEV_FILE WHERE ID = #{id} FOR UPDATE")
    DevFile lockPreparedCleanup(@Param("id") String id);

    /**
     * 统计文件记录数，包含已逻辑删除的记录
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    @Select("SELECT COUNT(*) FROM DEV_FILE WHERE ID = #{id}")
    long countIncludingDeleted(@Param("id") String id);

    /**
     * 查询原文件的派生文件编号，包含已逻辑删除的记录
     *
     * @author xuyuxiang
     * @date 2026/12/23 10:00
     */
    @Select("SELECT ID FROM DEV_FILE WHERE EXT_JSON LIKE CONCAT(CONCAT('%\"parentFileId\":\"', #{id}), '\"%') ORDER BY ID")
    List<String> selectDerivedIds(@Param("id") String id);
}
