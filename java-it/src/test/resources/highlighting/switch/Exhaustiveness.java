class Exhaustiveness {
    int expression(Object o) {
        return switch (<error descr="switch.incomplete">o</error>) {
            case String s -> 1;
        };
    }

    void statement(Object o) {
        switch (<error descr="switch.incomplete">o</error>) {
            case String s -> {
            }
        }
    }

    sealed interface Shape permits Circle, Square {
    }

    record Circle() implements Shape {
    }

    record Square() implements Shape {
    }

    int sealed(Shape shape) {
        return switch (shape) {
            case Circle c -> 1;
            case Square s -> 2;
        };
    }
}
