package com.hanchi.account;

/** 홍길동은 홍*동, 두 글자 이름 김한은 김*로 가린다. */
public final class NameMasker {

    private NameMasker() {
    }

    public static String mask(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        if (name.length() <= 2) {
            return name.charAt(0) + "*";
        }
        return name.charAt(0) + "*".repeat(name.length() - 2) + name.charAt(name.length() - 1);
    }
}
