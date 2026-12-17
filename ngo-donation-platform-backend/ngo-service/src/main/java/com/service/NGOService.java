package com.service;

import com.dto.ClaimRequestDTO;
import com.dto.NGODocumentDto;
import com.dto.NGODto;
import com.dto.PackageDto;
import com.entity.NGO;
import com.entity.NGODocument;
import com.entity.NGOStatus;
import com.entity.Package;
import com.entity.PackageImage;
import com.entity.PackageItem;
import com.repository.NGORepository;
import com.repository.NGODocumentRepository;
import com.repository.PackageImageRepository;
import com.repository.PackageRepository;
import com.exceptions.EntityNotFoundException;
import com.dto.DocumentDownload;
import com.dto.NgoRegisterRequest;
import com.ngo.security.JwtUserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import com.repository.NgoDocumentSummary;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Transactional
public class NGOService {

    private final NGORepository ngoRepository;
    private final NGODocumentRepository documentRepository;
    private final PackageRepository packageRepository;
    private final PackageImageRepository packageImageRepository;
    private final KafkaTemplate<String,NGODto> ngoKafkaTemplate;
    private final KafkaTemplate<String, ClaimRequestDTO> claimRequestKafkaTemplate;
    private final RestTemplate restTemplate;

    @Value("${donation.service.url}")
    private String donationServiceUrl;

    @Value("${app.pickup.no-show-ban-threshold:2}")
    private int noShowBanThreshold;

    public NGOService(
            NGORepository ngoRepository,
            NGODocumentRepository documentRepository,
            PackageRepository packageRepository,
            PackageImageRepository packageImageRepository,
            KafkaTemplate<String, NGODto> ngoKafkaTemplate,
            KafkaTemplate<String, ClaimRequestDTO> claimRequestKafkaTemplate,
            RestTemplate restTemplate
    ) {
        this.ngoRepository = ngoRepository;
        this.documentRepository = documentRepository;
        this.packageRepository = packageRepository;
        this.packageImageRepository = packageImageRepository;
        this.ngoKafkaTemplate = ngoKafkaTemplate;
        this.claimRequestKafkaTemplate = claimRequestKafkaTemplate;
        this.restTemplate = restTemplate;
    }

    public NGO registerNGO(Long userId) {
        return registerNGO(userId, null);
    }

    public NGO registerNGO(Long userId, NgoRegisterRequest profile) {
        NGO ngo = new NGO();
        ngo.setUserId(userId);
        ngo.setStatus(NGOStatus.PENDING);
        if (profile != null) {
            ngo.setName(NGO.emptyToNull(profile.getName()));
            ngo.setAddress(NGO.emptyToNull(profile.getAddress()));
            ngo.setDescription(NGO.emptyToNull(profile.getDescription()));
            ngo.setContactEmail(NGO.emptyToNull(profile.getContactEmail()));
        }
        return ngoRepository.save(ngo);
    }

    private NGO requireOwnedNgo(Long ngoId, Long userId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        NgoAccessControl.assertOwner(ngo, userId);
        return ngo;
    }

    public NGODto getNGOByUserId(Long userId) {
        NGO ngo = ngoRepository.findByUserId(userId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found for user " + userId));
        return toDto(ngo);
    }

    /** Returns existing NGO profile or creates an empty PENDING stub (e.g. after signup). */
    public NGODto getOrCreateNGOByUserId(Long userId) {
        NGO ngo = ngoRepository.findByUserId(userId)
                .orElseGet(() -> registerNGO(userId));
        return toDto(ngo);
    }

    public NGODto updateStatusByAdmin(Long ngoId, NGOStatus status) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        ngo.setStatus(status);
        return toDto(ngoRepository.save(ngo));
    }

    public DocumentDownload getDocumentDownload(Long ngoId, Long documentId, JwtUserPrincipal principal) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        assertAdminOrOwner(principal, ngo);
        NGODocument doc = documentRepository.findByIdAndNgo_Id(documentId, ngoId)
                .orElseThrow(() -> new EntityNotFoundException("Document not found"));
        return new DocumentDownload(doc.getFileName(), doc.getDocumentData());
    }

    private static void assertAdminOrOwner(JwtUserPrincipal principal, NGO ngo) {
        if (principal == null) {
            throw new IllegalStateException("Authentication required");
        }
        boolean admin = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
        if (!admin && !principal.getId().equals(ngo.getUserId())) {
            throw new IllegalStateException("Access denied");
        }
    }

    public NGODto submitForReview(Long ngoId, Long userId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        if (!userId.equals(ngo.getUserId())) {
            throw new IllegalStateException("You can only submit your own organization profile");
        }
        if (ngo.getStatus() == NGOStatus.APPROVED) {
            return toDto(ngo);
        }
        long docCount = documentRepository.countByNgo_Id(ngoId);
        List<String> missing = NgoProfileCompletion.missingFields(ngo, docCount);
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Complete your profile before submitting for review: " + String.join(", ", missing));
        }
        ngo.setStatus(NGOStatus.UNDER_REVIEW);
        return toDto(ngoRepository.save(ngo));
    }


    // ✅ Upload one or more documents
    public Set<NGODocumentDto> uploadDocuments(Long ngoId, Long userId, List<MultipartFile> files) throws IOException {
        NGO ngo = requireOwnedNgo(ngoId, userId);
        NgoAccessControl.assertDocumentsEditable(ngo);

        Set<NGODocumentDto> uploadedDocs = new HashSet<>();

        for (MultipartFile file : files) {
            NGODocument doc = new NGODocument();
            doc.setFileName(file.getOriginalFilename());
            doc.setDocumentData(file.getBytes());
            doc.setNgo(ngo);

            uploadedDocs.add(toDocumentDto(documentRepository.save(doc)));
        }

        return uploadedDocs;
    }

    private NGODocumentDto toDocumentDto(NGODocument doc) {
        NGODocumentDto dto = new NGODocumentDto();
        dto.setId(doc.getId());
        dto.setFileName(doc.getFileName());
        return dto;
    }

    // ✅ Get all docs for NGO
    public Set<NGODocument> getDocuments(Long ngoId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        return ngo.getDocuments();
    }

    // ✅ Update NGO details (only allowed fields)
    // ✅ NGOService
    public NGO updateNGO(Long ngoId, Long userId, NGO updatedData) {
        NGO existing = requireOwnedNgo(ngoId, userId);
        NgoAccessControl.assertProfileEditable(existing);

        if (updatedData.getName() != null) {
            existing.setName(NGO.emptyToNull(updatedData.getName()));
        }
        if (updatedData.getDescription() != null) {
            existing.setDescription(NGO.emptyToNull(updatedData.getDescription()));
        }
        if (updatedData.getAddress() != null) {
            existing.setAddress(NGO.emptyToNull(updatedData.getAddress()));
        }
        if (updatedData.getPhoneNumber() != null) {
            existing.setPhoneNumber(NGO.emptyToNull(updatedData.getPhoneNumber()));
        }
        if (updatedData.getContactEmail() != null) {
            existing.setContactEmail(NGO.emptyToNull(updatedData.getContactEmail()));
        }
        if (updatedData.getImages() != null && !updatedData.getImages().isEmpty()) {
            existing.setImages(updatedData.getImages());
        }

        return ngoRepository.save(existing);
    }


    //admin methods
    // ✅ Get NGO by ID
    public NGODto getNGOById(Long ngoId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        return toDto(ngo);
    }

    private NGODto toDto(NGO ngo) {
        long docCount = documentRepository.countByNgo_Id(ngo.getId());
        NGODto ngoD = new NGODto();
        ngoD.setId(ngo.getId());
        ngoD.setUserId(ngo.getUserId());
        ngoD.setName(ngo.getName());
        ngoD.setAddress(ngo.getAddress());
        ngoD.setDescription(ngo.getDescription());
        ngoD.setPhoneNumber(ngo.getPhoneNumber());
        ngoD.setContactEmail(ngo.getContactEmail());
        ngoD.setNgoStatus(ngo.getStatus().toString());
        ngoD.setConsecutiveItemNoShowCount(ngo.getConsecutiveItemNoShowCount());
        ngoD.setItemClaimBanned(ngo.isItemClaimBanned());
        if (ngo.getItemClaimBannedAt() != null) {
            ngoD.setItemClaimBannedAt(ngo.getItemClaimBannedAt().toString());
        }

        List<String> missing = NgoProfileCompletion.missingFields(ngo, docCount);
        ngoD.setMissingProfileFields(missing);
        ngoD.setProfileComplete(missing.isEmpty());
        ngoD.setProfileCompletionPercent(NgoProfileCompletion.percentComplete(ngo, docCount));

        Set<NGODocumentDto> tdocs = new HashSet<>();
        for (NgoDocumentSummary summary : documentRepository.findSummariesByNgo_Id(ngo.getId())) {
            NGODocumentDto nd = new NGODocumentDto();
            nd.setId(summary.getId());
            nd.setFileName(summary.getFileName());
            tdocs.add(nd);
        }
        ngoD.setDocuments(tdocs);
        ngoD.setHasOrganizationImage(ngo.getImages() != null && !ngo.getImages().isEmpty());
        return ngoD;
    }

    public void sendToVerify(NGODto ngoDto){
        NGO ngo=new NGO();
        if(ngoDto.getAddress()!=null) ngo.setAddress(ngoDto.getAddress());
        if(ngoDto.getUserId()!=null) ngo.setUserId(ngoDto.getUserId());
        if(ngoDto.getDescription()!=null) ngo.setDescription(ngoDto.getDescription());
        if(ngoDto.getImages()!=null) ngo.setImages(ngoDto.getImages());
        if(ngoDto.getPhoneNumber()!=null) ngo.setPhoneNumber(ngoDto.getPhoneNumber());
        if(ngoDto.getContactEmail()!=null) ngo.setContactEmail(ngoDto.getContactEmail());
        if(ngoDto.getDocuments()!=null){
            Set<NGODocument> newDocs=new HashSet<>();
            Set<NGODocumentDto> docs=ngoDto.getDocuments();
            for(NGODocumentDto nd:docs){
                NGODocument doc=new NGODocument();
                doc.setNgo(ngo);
                doc.setFileName(nd.getFileName());
                doc.setDocumentData(nd.getDocumentData());
                newDocs.add(doc);
            }
            ngo.setDocuments(newDocs);
        }
        ngoRepository.save(ngo);
        ngoKafkaTemplate.send("ngo-save-request",ngoDto);

    }

    public void deleteNGO(Long id){
        Optional<NGO> user=ngoRepository.findById(id);
        if(user.isPresent()){
            NGO ngo=user.get();
            NGODto ngoD=new NGODto();
            ngoD.setId(ngo.getId());
            ngoD.setUserId(ngo.getUserId());
            ngoD.setName(ngo.getName());
            ngoD.setAddress(ngo.getAddress());
            ngoD.setDescription(ngo.getDescription());
            ngoD.setNgoStatus(ngo.getStatus().toString());
            Set<NGODocument> documents=ngo.getDocuments();
            Set<NGODocumentDto> tdocs=new HashSet<>();
            for(NGODocument ngoDocs:documents){
                NGODocumentDto nd=new NGODocumentDto();
                nd.setId(ngoDocs.getId());
                nd.setFileName(ngoDocs.getFileName());
                nd.setDocumentData(ngoDocs.getDocumentData());
                tdocs.add(nd);
            }
            ngoD.setDocuments(tdocs);
            ngoD.setImages(ngo.getImages());
            ngoD.setPhoneNumber(ngo.getPhoneNumber());
            ngoD.setContactEmail(ngo.getContactEmail());

            ngoKafkaTemplate.send("ngo-save-request",ngoD);
        }

    }

    public void deleteById(Long id){
        ngoRepository.deleteById(id);
    }

    public List<NGODto> getNGOByStatus(NGOStatus status) {
        // Fetch all NGOs with the given status
        List<NGO> ngos = ngoRepository.findByStatus(status);

        // Map each NGO entity to NGODto
        List<NGODto> ngoDtos = new ArrayList<>();
        for (NGO ngo : ngos) {
            ngoDtos.add(toDto(ngo));
        }

        return ngoDtos;
    }


    // ✅ Get all APPROVED NGOs (only visible ones to donors)
    public List<NGO> getAllNGOs() {
        return ngoRepository.findAll()
                .stream()
                .filter(ngo -> ngo.getStatus() == NGOStatus.APPROVED)
                .toList();
    }


    public void deactivateNGO(Long ngoId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));

        ngo.setStatus(NGOStatus.DEACTIVATED); // ✅ soft delete by status
        ngoRepository.save(ngo);
    }


    public void uploadOrganizationLogo(Long ngoId, Long userId, MultipartFile file) throws IOException {
        NGO ngo = requireOwnedNgo(ngoId, userId);
        NgoAccessControl.assertApproved(ngo);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Logo file is required");
        }
        HashSet<byte[]> logos = new HashSet<>();
        logos.add(file.getBytes());
        ngo.setImages(logos);
        ngoRepository.save(ngo);
    }

    public byte[] getOrganizationLogo(Long ngoId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        if (ngo.getStatus() != NGOStatus.APPROVED) {
            throw new IllegalStateException("Organization is not visible to donors");
        }
        if (ngo.getImages() == null || ngo.getImages().isEmpty()) {
            return null;
        }
        return ngo.getImages().iterator().next();
    }

    public PackageDto createPackage(
            Long ngoId,
            Long userId,
            String title,
            Double amount,
            List<String> itemNames,
            List<MultipartFile> imageFiles
    ) throws IOException {
        NGO ngo = requireOwnedNgo(ngoId, userId);
        NgoAccessControl.assertApproved(ngo);

        Package pkg = new Package();
        pkg.setNgo(ngo);
        pkg.setTitle(title.trim());
        pkg.setAmount(amount);

        if (itemNames != null) {
            List<PackageItem> items = new ArrayList<>();
            for (String name : itemNames) {
                if (StringUtils.hasText(name)) {
                    PackageItem item = new PackageItem();
                    item.setName(name.trim());
                    items.add(item);
                }
            }
            pkg.setItems(items);
        }

        Package saved = packageRepository.save(pkg);

        if (imageFiles != null) {
            for (MultipartFile file : imageFiles) {
                if (file == null || file.isEmpty()) {
                    continue;
                }
                PackageImage img = new PackageImage();
                img.setImage(file.getBytes());
                img.setPkg(saved);
                packageImageRepository.save(img);
            }
        }

        return toPackageDto(packageRepository.findById(saved.getId()).orElse(saved));
    }

    public PackageDto createPackage(Long ngoId, Long userId, Package pkg) {
        List<String> itemNames = new ArrayList<>();
        if (pkg.getItems() != null) {
            for (PackageItem item : pkg.getItems()) {
                if (item != null && StringUtils.hasText(item.getName())) {
                    itemNames.add(item.getName());
                }
            }
        }
        try {
            return createPackage(ngoId, userId, pkg.getTitle(), pkg.getAmount(), itemNames, List.of());
        } catch (IOException e) {
            throw new IllegalStateException("Could not create package", e);
        }
    }

    public List<PackageDto> listPackageDtos(Long ngoId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        if (ngo.getStatus() != NGOStatus.APPROVED) {
            throw new IllegalStateException("Organization is not visible to donors");
        }
        return packageRepository.findByNgo_Id(ngoId).stream().map(this::toPackageDto).toList();
    }

    public byte[] getPackageImage(Long ngoId, Long packageId, Long imageId) {
        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        if (ngo.getStatus() != NGOStatus.APPROVED) {
            throw new IllegalStateException("Organization is not visible to donors");
        }
        PackageImage image = packageImageRepository.findByIdAndPkg_Id(imageId, packageId)
                .orElseThrow(() -> new EntityNotFoundException("Package image not found"));
        return image.getImage();
    }

    private PackageDto toPackageDto(Package pkg) {
        PackageDto dto = new PackageDto();
        dto.setId(pkg.getId());
        dto.setTitle(pkg.getTitle());
        dto.setAmount(pkg.getAmount());
        dto.setItems(pkg.getItems() != null ? pkg.getItems() : List.of());
        dto.setImageIds(packageImageRepository.findIdsByPackageId(pkg.getId()));
        return dto;
    }
    /**
     * Approved NGO creates a claim synchronously against donation-service (JWT forwarded).
     * Falls back to Kafka only if the REST call cannot be completed.
     */
    public ClaimRequestDTO createClaim(Long userId, ClaimRequestDTO claimRequestDTO, String authorizationHeader) {
        NGO ngo = ngoRepository.findByUserId(userId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found for user " + userId));
        NgoAccessControl.assertApproved(ngo);
        if (claimRequestDTO == null || claimRequestDTO.getDonationId() <= 0) {
            throw new IllegalArgumentException("donationId is required to create a claim");
        }
        // createClaim is the in-kind handshake API; money/bundles use updateDonationStatus (Accept)
        assertMayCreateItemClaim(ngo);
        // Always bind claim to the authenticated NGO — never trust client-supplied ngoId
        claimRequestDTO.setNgoId(ngo.getId());
        claimRequestDTO.setStatus("PENDING");

        if (authorizationHeader != null && !authorizationHeader.isBlank()) {
            try {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set(HttpHeaders.AUTHORIZATION, authorizationHeader);
                Map<String, Object> body = new HashMap<>();
                body.put("donationId", claimRequestDTO.getDonationId());
                body.put("ngoId", claimRequestDTO.getNgoId());
                ClaimRequestDTO created = restTemplate.postForObject(
                        donationServiceUrl + "/claims",
                        new HttpEntity<>(body, headers),
                        ClaimRequestDTO.class
                );
                if (created != null) {
                    return created;
                }
            } catch (HttpStatusCodeException ex) {
                throw new IllegalArgumentException(extractRemoteMessage(ex));
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException(
                        ex.getMessage() != null ? ex.getMessage() : "Claim create failed");
            }
        }

        // Fallback for internal callers without a user JWT
        claimRequestKafkaTemplate.send("claim-create-request", claimRequestDTO);
        return claimRequestDTO;
    }

    /** ITEM claim handshake only — money/bundles use {@link #updateDonationStatus}. */
    public void assertMayCreateItemClaim(NGO ngo) {
        if (ngo != null && ngo.isItemClaimBanned()) {
            throw new IllegalArgumentException(
                    "Your organization is temporarily blocked from claiming in-kind items after "
                            + noShowBanThreshold
                            + " consecutive pickup no-shows. Money and support bundles are still available. Contact an admin to clear the ban.");
        }
    }

    public boolean isItemClaimBanned(Long ngoId) {
        return ngoRepository.findById(ngoId).map(NGO::isItemClaimBanned).orElse(false);
    }

    /**
     * Record an ITEM pickup no-show. After threshold consecutive no-shows, ban new item claims and notify.
     * {@code claimId} makes counting idempotent under Kafka redelivery.
     */
    public NGODto recordItemNoShow(Long ngoId, Long claimId) {
        NGO ngo = ngoRepository.findByIdForUpdate(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        if (claimId != null && claimId > 0 && claimId.equals(ngo.getLastItemNoShowClaimId())) {
            return toDto(ngo);
        }
        if (ngo.isItemClaimBanned()) {
            if (claimId != null && claimId > 0) {
                ngo.setLastItemNoShowClaimId(claimId);
            }
            if (ngo.getConsecutiveItemNoShowCount() < noShowBanThreshold) {
                ngo.setConsecutiveItemNoShowCount(noShowBanThreshold);
                return toDto(ngoRepository.save(ngo));
            }
            return claimId != null && claimId > 0 ? toDto(ngoRepository.save(ngo)) : toDto(ngo);
        }
        int next = ngo.getConsecutiveItemNoShowCount() + 1;
        ngo.setConsecutiveItemNoShowCount(next);
        if (claimId != null && claimId > 0) {
            ngo.setLastItemNoShowClaimId(claimId);
        }
        boolean newlyBanned = next >= noShowBanThreshold;
        if (newlyBanned) {
            ngo.setItemClaimBanned(true);
            ngo.setItemClaimBannedAt(LocalDateTime.now());
        }
        NGO saved = ngoRepository.save(ngo);
        NGODto dto = toDto(saved);
        if (newlyBanned) {
            ngoKafkaTemplate.send("ngo-item-claim-banned", dto);
        }
        return dto;
    }

    /** Successful door collection resets the consecutive no-show streak (ban stays until admin clear). */
    public NGODto resetItemNoShowStreak(Long ngoId) {
        NGO ngo = ngoRepository.findByIdForUpdate(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        if (ngo.getConsecutiveItemNoShowCount() == 0) {
            return toDto(ngo);
        }
        ngo.setConsecutiveItemNoShowCount(0);
        return toDto(ngoRepository.save(ngo));
    }

    public NGODto clearItemClaimBan(Long ngoId) {
        NGO ngo = ngoRepository.findByIdForUpdate(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found with id " + ngoId));
        ngo.setItemClaimBanned(false);
        ngo.setItemClaimBannedAt(null);
        ngo.setConsecutiveItemNoShowCount(0);
        ngo.setLastItemNoShowClaimId(null);
        return toDto(ngoRepository.save(ngo));
    }

    /**
     * Approved NGO updates a directed donation (ACCEPTED / NOT_AVAILABLE).
     * ngoId is bound from the authenticated organization — never from the client.
     */
    public Map<String, Object> updateDonationStatus(
            Long userId,
            Long donationId,
            String status,
            String authorizationHeader
    ) {
        NGO ngo = ngoRepository.findByUserId(userId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found for user " + userId));
        NgoAccessControl.assertApproved(ngo);
        if (donationId == null || donationId <= 0) {
            throw new IllegalArgumentException("donationId is required");
        }
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("status is required");
        }
        String normalized = status.trim().toUpperCase();
        if (!"ACCEPTED".equals(normalized) && !"NOT_AVAILABLE".equals(normalized)) {
            throw new IllegalArgumentException("NGO can only set ACCEPTED or NOT_AVAILABLE");
        }
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            throw new IllegalArgumentException("Authorization required");
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.AUTHORIZATION, authorizationHeader);
            String url = donationServiceUrl
                    + "/donations/" + donationId
                    + "/status?status=" + normalized
                    + "&ngoId=" + ngo.getId();
            @SuppressWarnings("unchecked")
            Map<String, Object> updated = restTemplate.exchange(
                    url,
                    org.springframework.http.HttpMethod.PATCH,
                    new HttpEntity<>(headers),
                    Map.class
            ).getBody();
            return updated != null ? updated : Map.of();
        } catch (HttpStatusCodeException ex) {
            throw new IllegalArgumentException(extractRemoteMessage(ex));
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException(
                    ex.getMessage() != null ? ex.getMessage() : "Donation status update failed");
        }
    }

    private static String extractRemoteMessage(HttpStatusCodeException ex) {
        String body = ex.getResponseBodyAsString();
        if (body == null || body.isBlank()) {
            return ex.getStatusText() != null ? ex.getStatusText() : "Request failed";
        }
        String trimmed = body.trim();
        // Prefer JSON "message" field when donation-service returns an error body
        int msgIdx = trimmed.indexOf("\"message\"");
        if (msgIdx >= 0) {
            int colon = trimmed.indexOf(':', msgIdx);
            int firstQuote = trimmed.indexOf('"', colon + 1);
            int secondQuote = firstQuote >= 0 ? trimmed.indexOf('"', firstQuote + 1) : -1;
            if (firstQuote >= 0 && secondQuote > firstQuote) {
                return trimmed.substring(firstQuote + 1, secondQuote);
            }
        }
        return trimmed.length() > 300 ? trimmed.substring(0, 300) : trimmed;
    }

}
