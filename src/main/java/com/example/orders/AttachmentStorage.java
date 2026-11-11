package com.example.orders;

import java.util.List;
import java.util.Map;

public interface AttachmentStorage {
    record Link(String url, String method, Map<String, List<String>> headers, long expiresInSeconds) {}
    Link upload(String key, String contentType, long size, String checksum);
    Link download(String key);
}
