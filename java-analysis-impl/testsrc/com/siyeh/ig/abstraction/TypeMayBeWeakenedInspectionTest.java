package com.siyeh.ig.abstraction;

import com.intellij.java.language.LanguageLevel;
import com.siyeh.ig.IGInspectionTestCase;

public class TypeMayBeWeakenedInspectionTest extends IGInspectionTestCase {

  public void test() throws Exception {
    TypeMayBeWeakenedInspection inspection =
      new TypeMayBeWeakenedInspection();
    inspection.doNotWeakenToJavaLangObject = false;
    inspection.onlyWeakentoInterface = false;
    LanguageLevelProjectExtension levelProjectExtension = LanguageLevelProjectExtension.getInstance(getProject());
    LanguageLevel level = levelProjectExtension.getLanguageLevel();
    try {
      levelProjectExtension.setLanguageLevel(LanguageLevel.JDK_1_7);
      doTest("com/siyeh/igtest/abstraction/weaken_type", inspection);
    }
    finally {
      levelProjectExtension.setLanguageLevel(level);
    }
  }
}