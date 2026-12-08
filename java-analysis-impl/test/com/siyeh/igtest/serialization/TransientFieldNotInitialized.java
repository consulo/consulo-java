package com.siyeh.igtest.serialization;

import java.io.*;

public class TransientFieldNotInitialized implements Serializable {
    private transient String s = "bas";

    public TransientFieldNotInitialized() {
        this.s = "asdf";
    }

    public static void main(String[] args)
            throws IOException, ClassNotFoundException {
        ByteArrayOutputStream byteOut = new ByteArrayOutputStream(1000);
        ObjectOutputStream out = new ObjectOutputStream(
                byteOut);
        out.writeObject(new TransientFieldNotInitialized());
        byte[] bytes = byteOut.toByteArray();
        ObjectInputStream in = new ObjectInputStream(
                new ByteArrayInputStream(bytes));
        TransientFieldNotInitialized test = (TransientFieldNotInitialized) in.readObject();
        System.out.println("test: " + test.s);
    }
}
