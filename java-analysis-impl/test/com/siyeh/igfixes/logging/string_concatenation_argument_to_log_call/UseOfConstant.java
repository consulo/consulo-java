import org.slf4j.*;

class UseOfConstant {

    void foo() {
        Logger logger = LoggerFactory.getLogger(UseOfConstant.class);
        String CONST = "const";
        String var = "var";
        logger.in<caret>fo("string " + (var) + CONST);
    }
}