class IncompatiblePattern {
    void test(String s) {
        switch (s) {
            case <error descr="type.incompatible">Integer i</error> -> {
            }
            default -> {
            }
        }
    }
}
