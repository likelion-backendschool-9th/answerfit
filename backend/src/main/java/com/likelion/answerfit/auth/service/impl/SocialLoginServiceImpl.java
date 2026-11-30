package com.likelion.answerfit.auth.service.impl;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.likelion.answerfit.auth.client.SocialLoginClient;
import com.likelion.answerfit.auth.dto.SocialUserInfo;
import com.likelion.answerfit.auth.jwt.TokenService;
import com.likelion.answerfit.auth.service.SocialLoginService;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.entity.SocialProvider;
import com.likelion.answerfit.user.entity.User;
import com.likelion.answerfit.user.entity.UserSocialAccount;
import com.likelion.answerfit.user.entity.UserStatus;
import com.likelion.answerfit.user.repository.UserRepository;
import com.likelion.answerfit.user.repository.UserSocialAccountRepository;

/** docs/backend/user/social-login.md */
@Service
public class SocialLoginServiceImpl implements SocialLoginService {

    /** 프론트 회원가입과 같은 규칙 */
    static final Pattern NICKNAME = Pattern.compile("^[가-힣A-Za-z0-9]{2,12}$");
    private static final int NICKNAME_TRIES = 20;

    private final Map<SocialProvider, SocialLoginClient> clients = new EnumMap<>(SocialProvider.class);
    private final UserRepository userRepository;
    private final UserSocialAccountRepository socialAccountRepository;
    private final TokenService tokenService;
    private final TransactionOperations transaction;
    private final IntSupplier nicknameNumber;

    @Autowired
    public SocialLoginServiceImpl(
            List<SocialLoginClient> clients,
            UserRepository userRepository,
            UserSocialAccountRepository socialAccountRepository,
            TokenService tokenService,
            TransactionOperations transaction) {
        // "회원" 뒤 숫자 후보를 넉넉히 둬서 회원이 늘어도 겹칠 일이 드물게 한다
        this(clients, userRepository, socialAccountRepository, tokenService, transaction,
                () -> ThreadLocalRandom.current().nextInt(1000, 1_000_000));
    }

    SocialLoginServiceImpl(
            List<SocialLoginClient> clients,
            UserRepository userRepository,
            UserSocialAccountRepository socialAccountRepository,
            TokenService tokenService,
            TransactionOperations transaction,
            IntSupplier nicknameNumber) {
        clients.forEach(client -> this.clients.put(client.provider(), client));
        this.userRepository = userRepository;
        this.socialAccountRepository = socialAccountRepository;
        this.tokenService = tokenService;
        this.transaction = transaction;
        this.nicknameNumber = nicknameNumber;
    }

    /** 제공자 호출은 DB 커넥션을 잡지 않도록 트랜잭션 밖에서 하고, 회원 찾기·가입만 트랜잭션으로 묶는다. */
    @Override
    public String loginOrSignUp(SocialProvider provider, String authorizationCode, String redirectUri) {
        SocialUserInfo userInfo = clientFor(provider).fetchUserInfo(authorizationCode, redirectUri);
        User user;
        try {
            user = transaction.execute(status -> findMemberOrSignUp(provider, userInfo));
        } catch (DataIntegrityViolationException e) {
            // 같은 소셜 계정이나 같은 닉네임으로 동시에 가입하면 유일 조건에 걸린다. 새 트랜잭션으로 한 번만 다시 한다.
            user = transaction.execute(status -> findMemberOrSignUp(provider, userInfo));
        }
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new CustomException(ErrorCode.SUSPENDED, suspendedMessage(user));
        }
        return tokenService.issue(user);
    }

    private SocialLoginClient clientFor(SocialProvider provider) {
        SocialLoginClient client = clients.get(provider);
        if (client == null) {
            throw new CustomException(ErrorCode.SOCIAL_NOT_CONFIGURED, provider.getDisplayName() + " 로그인이 아직 설정되지 않았어요.");
        }
        return client;
    }

    private User findMemberOrSignUp(SocialProvider provider, SocialUserInfo userInfo) {
        return socialAccountRepository.findByProviderAndProviderUserId(provider, userInfo.providerUserId())
                .map(account -> userRepository.findActiveById(account.getUser().getId())
                        .orElseThrow(() -> new CustomException(ErrorCode.WITHDRAWN)))
                .orElseGet(() -> signUpWithSocialAccount(provider, userInfo));
    }

    private User signUpWithSocialAccount(SocialProvider provider, SocialUserInfo userInfo) {
        if (userInfo.email() == null || userInfo.email().isBlank() || !userInfo.emailVerified()) {
            throw new CustomException(ErrorCode.EMAIL_NOT_VERIFIED,
                    provider.getDisplayName() + " 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.");
        }
        if (userRepository.existsByEmailIgnoreCase(userInfo.email())) {
            throw new CustomException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        User user = userRepository.save(User.createSocial(userInfo.email(), chooseNickname(userInfo.nickname())));
        socialAccountRepository.save(UserSocialAccount.builder()
                .user(user)
                .provider(provider)
                .providerUserId(userInfo.providerUserId())
                .providerEmail(userInfo.email())
                .build());
        return user;
    }

    /** 제공자의 닉네임이 규칙에 맞고 비어 있으면 쓰고, 아니면 "회원" 뒤에 숫자를 붙인다 */
    private String chooseNickname(String providerNickname) {
        if (providerNickname != null && NICKNAME.matcher(providerNickname).matches()
                && !userRepository.existsByNickname(providerNickname)) {
            return providerNickname;
        }
        for (int i = 0; i < NICKNAME_TRIES; i++) {
            String candidate = "회원" + nicknameNumber.getAsInt();
            if (!userRepository.existsByNickname(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("비어 있는 닉네임을 만들지 못했습니다.");
    }

    private static String suspendedMessage(User user) {
        String reason = user.getSuspendedReason();
        String base = ErrorCode.SUSPENDED.getMessage();
        return reason == null || reason.isBlank() ? base : base + " 사유: " + reason;
    }
}
