package com.siyeh.igtest.abstraction.weaken_type;

import com.siyeh.igtest.abstraction.weaken_type.sub.NumberAdderExtension;


public class NumberAdderDemo {

    public static void main( String[] args) {
        NumberAdderExtension adder = new NumberAdderExtension();

        int numberOne = adder.getNumberOne();
        System.out.println(numberOne);
    }

}