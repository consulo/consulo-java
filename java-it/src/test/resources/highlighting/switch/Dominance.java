class Dominance {
    void test(Object o) {
        switch (o) {
            case CharSequence cs -> {
            }
            case <error descr="switch.dominance.violation">String s</error> -> {
            }
            default -> {
            }
        }
    }
}
