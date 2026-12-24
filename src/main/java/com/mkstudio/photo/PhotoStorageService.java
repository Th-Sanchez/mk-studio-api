package com.mkstudio.photo;

public interface PhotoStorageService {

    void save(String storageKey, byte[] data);

    byte[] read(String storageKey);

    void delete(String storageKey);
}
