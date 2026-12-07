package com.printflow.customer.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "user_profiles")
public class UserProfile {
    @Id @Column(name = "username", length = 120) private String username;
    @Column(name = "display_name", length = 120) private String displayName;
    @Column(name = "phone", length = 40) private String phone;
    @Column(name = "job_title", length = 120) private String jobTitle;
    @Column(name = "contact_email") private String contactEmail;
    @Basic(fetch = FetchType.LAZY) @Column(name = "photo") private byte[] photo;
    @Column(name = "photo_content_type", length = 40) private String photoContentType;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected UserProfile() {}
    public UserProfile(String username) { this.username = username; }
    @PrePersist @PreUpdate void touch() { updatedAt = Instant.now(); }

    public String getUsername() { return username; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String v) { displayName = v; }
    public String getPhone() { return phone; }
    public void setPhone(String v) { phone = v; }
    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String v) { jobTitle = v; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String v) { contactEmail = v; }
    public byte[] getPhoto() { return photo; }
    public void setPhoto(byte[] v) { photo = v; }
    public String getPhotoContentType() { return photoContentType; }
    public void setPhotoContentType(String v) { photoContentType = v; }
    public Instant getUpdatedAt() { return updatedAt; }
}
