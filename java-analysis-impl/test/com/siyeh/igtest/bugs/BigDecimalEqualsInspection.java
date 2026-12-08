package com.siyeh.igtest.bugs;

import java.math.BigDecimal;

public class BigDecimalEqualsInspection {
    public void foo()
    {
        BigDecimal foo = new BigDecimal(3);
        BigDecimal bar = new BigDecimal(3);
        foo.equals(bar);
        if(foo.equals(bar))
        {
            return;
        }
    }
}
