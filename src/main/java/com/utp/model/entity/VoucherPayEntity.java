package com.utp.model.entity;

import java.security.Timestamp;

//Comprobante de pago
public class VoucherPayEntity implements java.io.Serializable {
    private int idVoucherPay;
    private int idPay;
    private String fileUrl;
    private String fileName;
    private String mimeType; // formato detectado en servidor
    private String sha256;
    private Timestamp uploadDate;
    private String observationReview;

    public VoucherPayEntity() {
    }

    public VoucherPayEntity(int idVoucherPay, int idPay, String fileUrl, String fileName, String mimeType,
                            Timestamp uploadDate, String observationReview) {
        this.idVoucherPay = idVoucherPay;
        this.idPay = idPay;
        this.fileUrl = fileUrl;
        this.fileName = fileName;
        this.mimeType = mimeType;
        this.uploadDate = uploadDate;
        this.observationReview = observationReview;
    }

    public int getIdVoucherPay() {
        return idVoucherPay;
    }

    public void setIdVoucherPay(int idVoucherPay) {
        this.idVoucherPay = idVoucherPay;
    }

    public int getIdPay() {
        return idPay;
    }

    public void setIdPay(int idPay) {
        this.idPay = idPay;
    }

    public String getFileUrl() {
        return fileUrl;
    }

    public void setFileUrl(String fileUrl) {
        this.fileUrl = fileUrl;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public String getSha256() { return sha256; }

    public void setSha256(String sha256) { this.sha256 = sha256; }

    public Timestamp getUploadDate() {
        return uploadDate;
    }

    public void setUploadDate(Timestamp uploadDate) {
        this.uploadDate = uploadDate;
    }

    public String getObservationReview() {
        return observationReview;
    }

    public void setObservationReview(String observationReview) {
        this.observationReview = observationReview;
    }
}
