package com.printflow.customer.web;

import com.printflow.customer.domain.UserProfile;
import com.printflow.customer.repository.UserProfileRepository;
import com.printflow.customer.security.CurrentUser;
import com.printflow.customer.web.error.BadRequestException;
import com.printflow.customer.web.error.NotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Personal profile of the signed-in user (any role). A user can only read and write their own profile. */
@RestController
@RequestMapping("/api/profile/me")
@PreAuthorize("isAuthenticated()")
public class ProfileController {
    static final int MAX_PHOTO_BYTES = 512 * 1024;
    private static final List<String> TYPES = List.of("image/jpeg", "image/png", "image/webp");

    public record ProfileDto(String username, String displayName, String phone, String jobTitle, String contactEmail,
                             boolean hasPhoto, Instant updatedAt, List<String> roles) {}
    public record UpdateProfile(@Size(max = 120) String displayName,
                                @Size(max = 40) @Pattern(regexp = "^[0-9+()\\-. ]*$", message = "invalid phone") String phone,
                                @Size(max = 120) String jobTitle,
                                @Size(max = 255) @Email String contactEmail) {}

    private final UserProfileRepository repo;
    public ProfileController(UserProfileRepository repo) { this.repo = repo; }

    private ProfileDto dto(UserProfile p) {
        return new ProfileDto(p.getUsername(), p.getDisplayName(), p.getPhone(), p.getJobTitle(), p.getContactEmail(),
            p.getPhoto() != null, p.getUpdatedAt(), CurrentUser.roles().stream().sorted().toList());
    }

    @GetMapping
    public ProfileDto get() {
        String u = CurrentUser.username();
        return dto(repo.findById(u).orElseGet(() -> new UserProfile(u)));
    }

    @PutMapping
    public ProfileDto update(@Valid @RequestBody UpdateProfile r) {
        String u = CurrentUser.username();
        UserProfile p = repo.findById(u).orElseGet(() -> new UserProfile(u));
        p.setDisplayName(blank(r.displayName())); p.setPhone(blank(r.phone()));
        p.setJobTitle(blank(r.jobTitle())); p.setContactEmail(blank(r.contactEmail()));
        return dto(repo.save(p));
    }

    @PutMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProfileDto upload(@RequestParam("file") MultipartFile f) throws Exception {
        byte[] b = f.getBytes();
        if (b.length == 0 || b.length > MAX_PHOTO_BYTES) throw new BadRequestException("Photo must be 1 byte to 512 KB");
        String type = sniff(b);
        if (type == null || !TYPES.contains(type)) throw new BadRequestException("Only JPEG, PNG or WebP images are accepted");
        String u = CurrentUser.username();
        UserProfile p = repo.findById(u).orElseGet(() -> new UserProfile(u));
        p.setPhoto(b); p.setPhotoContentType(type);
        return dto(repo.save(p));
    }

    @GetMapping("/photo")
    public ResponseEntity<byte[]> photo() {
        UserProfile p = repo.findById(CurrentUser.username()).filter(x -> x.getPhoto() != null)
            .orElseThrow(() -> new NotFoundException("No photo"));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(p.getPhotoContentType()))
            .header("X-Content-Type-Options", "nosniff").cacheControl(CacheControl.noCache().cachePrivate()).body(p.getPhoto());
    }

    @DeleteMapping("/photo")
    public ProfileDto deletePhoto() {
        String u = CurrentUser.username();
        UserProfile p = repo.findById(u).orElseGet(() -> new UserProfile(u));
        p.setPhoto(null); p.setPhotoContentType(null);
        return dto(repo.save(p));
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    /** Content type from magic bytes, never from the client header. */
    static String sniff(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length > 8 && Arrays.equals(Arrays.copyOf(b, 8), new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})) return "image/png";
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }
}
