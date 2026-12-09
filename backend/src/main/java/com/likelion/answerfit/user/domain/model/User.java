package com.likelion.answerfit.user.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/** 회원. 이메일 가입 회원은 비밀번호 해시가 있고, 소셜 전용 회원은 비밀번호 해시가 null이다 */
public class User {

    /** 탈퇴한 회원의 닉네임. 탈퇴 회원은 닉네임 유일 조건에서 빠지므로 겹쳐도 된다 */
    public static final String WITHDRAWN_NICKNAME = "탈퇴회원";

    private final Long id;
    private String email;
    private String passwordHash;
    private String nickname;
    private String profileImageKey;
    private final Role role;
    private UserStatus status;
    private Instant suspendedAt;
    private String suspendedReason;
    /** 정지가 풀리는 날. 그 날 00:00(한국 시간)부터 정지가 아니다. null이면 영구 정지다 */
    private LocalDate suspendedUntil;
    /** 관리자가 마지막으로 정지를 푼 시각 */
    private Instant suspensionReleasedAt;
    private Instant deletedAt;

    private User(Long id, String email, String passwordHash, String nickname, String profileImageKey, Role role,
            UserStatus status, Instant suspendedAt, String suspendedReason, LocalDate suspendedUntil,
            Instant suspensionReleasedAt, Instant deletedAt) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.nickname = nickname;
        this.profileImageKey = profileImageKey;
        this.role = role;
        this.status = status;
        this.suspendedAt = suspendedAt;
        this.suspendedReason = suspendedReason;
        this.suspendedUntil = suspendedUntil;
        this.suspensionReleasedAt = suspensionReleasedAt;
        this.deletedAt = deletedAt;
    }

    private static User create(String email, String passwordHash, String nickname) {
        requireText(email, "이메일은 필수입니다.");
        requireText(nickname, "닉네임은 필수입니다.");
        return new User(null, email, passwordHash, nickname, null, Role.USER, UserStatus.ACTIVE, null, null, null, null, null);
    }

    public static User createLocal(String email, String passwordHash, String nickname) {
        requireText(passwordHash, "로컬 가입은 비밀번호가 필수입니다.");
        return create(email, passwordHash, nickname);
    }

    public static User createSocial(String email, String nickname) {
        return create(email, null, nickname);
    }

    /** 비밀번호 없는 관리자. 테스트에서만 쓴다. 운영의 관리자는 가입한 회원을 SQL이나 관리자 계정 화면으로 지정한다 */
    public static User createAdmin(String email, String nickname) {
        requireText(email, "이메일은 필수입니다.");
        requireText(nickname, "닉네임은 필수입니다.");
        return new User(null, email, null, nickname, null, Role.ADMIN, UserStatus.ACTIVE, null, null, null, null, null);
    }

    /** 저장소에서 읽은 회원 */
    public static User restore(Long id, String email, String passwordHash, String nickname, String profileImageKey,
            Role role, UserStatus status, Instant suspendedAt, String suspendedReason, LocalDate suspendedUntil,
            Instant suspensionReleasedAt, Instant deletedAt) {
        return new User(Objects.requireNonNull(id), email, passwordHash, nickname, profileImageKey, role, status,
                suspendedAt, suspendedReason, suspendedUntil, suspensionReleasedAt, deletedAt);
    }

    /** 정지 기간이 없는 회원(영구 정지이거나 정지되지 않음) */
    public static User restore(Long id, String email, String passwordHash, String nickname, String profileImageKey,
            Role role, UserStatus status, Instant suspendedAt, String suspendedReason, Instant deletedAt) {
        return restore(id, email, passwordHash, nickname, profileImageKey, role, status, suspendedAt, suspendedReason,
                null, null, deletedAt);
    }

    public void changeNickname(String nickname) {
        requireText(nickname, "닉네임은 필수입니다.");
        this.nickname = nickname;
    }

    /** null이면 기본 로고로 되돌린다 */
    public void changeProfileImage(String profileImageKey) {
        this.profileImageKey = profileImageKey;
    }

    public void changePassword(String passwordHash) {
        requireText(passwordHash, "비밀번호는 필수입니다.");
        this.passwordHash = passwordHash;
    }

    /** 영구 정지 */
    public void suspend(String reason) {
        requireState(status == UserStatus.ACTIVE, "정상 회원만 이용 정지할 수 있습니다.");
        this.status = UserStatus.SUSPENDED;
        this.suspendedAt = Instant.now();
        this.suspendedReason = reason;
        this.suspendedUntil = null;
    }

    /**
     * 정지한다. until(그 날 00:00 한국 시간에 풀림)이 null이면 영구다. today는 한국 시간의 오늘이다.
     * 기간이 지나 풀린 정지는 다시 정지할 수 있다
     */
    public void suspend(String reason, LocalDate until, LocalDate today) {
        requireText(reason, "정지 사유는 필수입니다.");
        requireState(!isSuspendedOn(today), "이미 이용 정지된 회원입니다.");
        if (until != null && !until.isAfter(today)) {
            throw new IllegalArgumentException("정지가 풀리는 날은 오늘보다 뒤여야 합니다.");
        }
        this.status = UserStatus.SUSPENDED;
        this.suspendedAt = Instant.now();
        this.suspendedReason = reason;
        this.suspendedUntil = until;
    }

    public void activate() {
        requireState(status == UserStatus.SUSPENDED, "이용 정지된 회원만 해제할 수 있습니다.");
        this.status = UserStatus.ACTIVE;
        this.suspendedAt = null;
        this.suspendedReason = null;
        this.suspendedUntil = null;
        this.suspensionReleasedAt = Instant.now();
    }

    /** 오늘(한국 시간) 정지 중인지. 풀리는 날이 지난 정지는 정지가 아니다 */
    public boolean isSuspendedOn(LocalDate today) {
        return status == UserStatus.SUSPENDED && (suspendedUntil == null || today.isBefore(suspendedUntil));
    }

    /** 풀리는 날이 지난 정지는 ACTIVE로 본다 */
    public UserStatus statusOn(LocalDate today) {
        return isSuspendedOn(today) ? UserStatus.SUSPENDED : UserStatus.ACTIVE;
    }

    /**
     * 탈퇴한다. 행은 남기고(soft delete) 누구인지 알 수 없게 이메일·닉네임을 바꾸고 비밀번호와 프로필 사진을 지운다.
     * 저장된 회원만 탈퇴할 수 있다
     */
    public void withdraw() {
        requireState(id != null, "저장되지 않은 회원은 탈퇴할 수 없습니다.");
        requireState(deletedAt == null, "이미 탈퇴한 회원입니다.");
        this.deletedAt = Instant.now();
        this.email = withdrawnEmail(id);
        this.nickname = WITHDRAWN_NICKNAME;
        this.passwordHash = null;
        this.profileImageKey = null;
    }

    /** 실제로 메일을 받을 수 없는 주소(.invalid 최상위 도메인) */
    static String withdrawnEmail(Long id) {
        return "withdrawn-" + id + "@deleted.invalid";
    }

    public boolean isWithdrawn() {
        return deletedAt != null;
    }

    public boolean isSuspended() {
        return status == UserStatus.SUSPENDED;
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void requireState(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getNickname() {
        return nickname;
    }

    public String getProfileImageKey() {
        return profileImageKey;
    }

    public Role getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getSuspendedAt() {
        return suspendedAt;
    }

    public String getSuspendedReason() {
        return suspendedReason;
    }

    public LocalDate getSuspendedUntil() {
        return suspendedUntil;
    }

    public Instant getSuspensionReleasedAt() {
        return suspensionReleasedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
