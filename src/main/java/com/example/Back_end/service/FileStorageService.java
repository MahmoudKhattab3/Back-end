package com.example.Back_end.service;
import org.springframework.web.multipart.MultipartFile;
public interface FileStorageService { String storeProfileImage(MultipartFile file); void delete(String relativePath); }
