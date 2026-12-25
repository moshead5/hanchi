package com.hanchi.payment;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.MemberService;
import org.springframework.stereotype.Service;

@Service
public class TrainService {

    private final TrainProperties properties;
    private final CardService cardService;
    private final MemberService memberService;
    private final LoginCodes codes;

    TrainService(TrainProperties properties, CardService cardService, MemberService memberService, LoginCodes codes) {
        this.properties = properties;
        this.cardService = cardService;
        this.memberService = memberService;
        this.codes = codes;
    }

    public TrainResponse status() {
        return new TrainResponse(properties.enabled());
    }

    /** 고른 계좌의 카드로 결제하도록 카드번호를 함께 넘긴다. 카드가 없으면 만든다. */
    public TrainLoginResponse login(Long memberId, String accountNo, boolean trial) {
        if (!properties.enabled()) {
            throw new BusinessException(ErrorCode.TRAIN_NOT_READY);
        }
        String cardNo = cardService.issue(memberId, accountNo).cardNo();
        String name = memberService.getMyInfo(memberId).name();
        String code = codes.create(new MerchantLoginResponse(memberId.toString(), name, cardNo, trial));
        return new TrainLoginResponse(properties.loginUrl(code));
    }

    public MerchantLoginResponse use(String code) {
        MerchantLoginResponse login =
                codes.use(code).orElseThrow(() -> new BusinessException(ErrorCode.LOGIN_CODE_INVALID));
        memberService.requireActive(Long.valueOf(login.memberId()));
        return login;
    }
}
