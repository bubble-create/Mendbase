package com.repairsystem.dao;

import org.apache.ibatis.annotations.Param;

public interface AttachmentMapper {

    record Image(String contentType, byte[] content) {}

    void insert(@Param("id") String id, @Param("type") String type, @Param("content") byte[] content);

    Image get(@Param("id") String id, @Param("owner") Long owner);

    int claim(String id);

    void delete(String id);

    void purgeUnused();
}
