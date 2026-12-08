package com.siyeh.igtest.numeric.comparison_of_short_and_char;

public class ComparisonOfShortAndChar
{

    public int foo()
    {
        char bar = 'c';
        short baz = (short) bar2();
        boolean isEqual = bar == baz;
        System.out.println("isEqual = " + isEqual);
        boolean isNotEqual = bar != baz;
        System.out.println("isEqual = " + isEqual);
        return 3;
    }

    private char bar2()
    {
        return (char) 3;
    }
}
