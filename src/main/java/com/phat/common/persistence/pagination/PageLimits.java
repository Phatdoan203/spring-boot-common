package com.phat.common.persistence.pagination;

public final class PageLimits {
    private PageLimits() {}

    public static int offset(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new InvalidPageException();
        }
        return page * size;
    }
}
