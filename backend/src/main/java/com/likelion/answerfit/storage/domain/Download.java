package com.likelion.answerfit.storage.domain;
public record Download(String filename, String mediaType, long size, Upload.Content content) {}
