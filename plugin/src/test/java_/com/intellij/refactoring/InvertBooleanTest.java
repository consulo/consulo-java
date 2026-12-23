package com.intellij.refactoring;

import com.intellij.JavaTestUtil;
import consulo.language.editor.refactoring.invertBoolean.InvertBooleanProcessor;
import consulo.codeInsight.TargetElementUtilEx;
import consulo.language.editor.TargetElementUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;

import java.util.Set;

import static org.junit.Assert.assertTrue;

/**
 * @author ven
 */
public abstract class InvertBooleanTest extends LightRefactoringTestCase {
  @Override
  protected String getTestDataPath() {
    return JavaTestUtil.getJavaTestDataPath();
  }

  private static final String TEST_ROOT = "/refactoring/invertBoolean/";

  public void test1() throws Exception { doTest(); }

  public void test2() throws Exception { doTest(); } //inverting breaks overriding

  public void testParameter() throws Exception { doTest(); } //inverting boolean parameter

  public void testParameter1() throws Exception { doTest(); } //inverting boolean parameter more advanced stuff
  public void testUnusedReturnValue() throws Exception { doTest(); }

  public void testInnerClasses() throws Exception {doTest();}
  public void testAnonymousClasses() throws Exception {doTest();}

  private void doTest() throws Exception {
    configureByFile(TEST_ROOT + getTestName(true) + ".java");
    PsiElement element = TargetElementUtil.findTargetElement(myEditor, Set.of(TargetElementUtilEx.ELEMENT_NAME_ACCEPTED));
    assertTrue(element instanceof PsiNamedElement);

    PsiNamedElement namedElement = (PsiNamedElement)element;
    String name = namedElement.getName();
    new InvertBooleanProcessor(namedElement, name + "Inverted").run();
    checkResultByFile(TEST_ROOT + getTestName(true) + "_after.java");
  }

}
