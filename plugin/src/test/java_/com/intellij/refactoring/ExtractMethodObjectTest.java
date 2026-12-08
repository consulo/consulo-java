package com.intellij.refactoring;

import com.intellij.JavaTestUtil;
import com.intellij.java.impl.refactoring.extractMethodObject.ExtractMethodObjectHandler;
import com.intellij.java.impl.refactoring.extractMethodObject.ExtractMethodObjectProcessor;
import com.intellij.java.language.psi.PsiMethod;
import consulo.application.Application;
import consulo.codeInsight.TargetElementUtilEx;
import consulo.language.editor.TargetElementUtil;
import consulo.language.psi.PsiElement;

import java.util.Set;

import static org.junit.Assert.assertTrue;

/**
 * @author anna
 * @since 2008-05-06
 */
public abstract class ExtractMethodObjectTest extends LightRefactoringTestCase {
  @Override
  protected String getTestDataPath() {
    return JavaTestUtil.getJavaTestDataPath();
  }

  private void doTest() throws Exception {
    doTest(true);
  }

  private void doTest(boolean createInnerClass) throws Exception {
    String testName = getTestName(false);
    configureByFile("/refactoring/extractMethodObject/" + testName + ".java");
    PsiElement element = TargetElementUtil.findTargetElement(myEditor, Set.of(TargetElementUtilEx.ELEMENT_NAME_ACCEPTED));
    assertTrue(element instanceof PsiMethod);
    PsiMethod method = (PsiMethod) element;

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
ExtractMethodObjectProcessor processor =
      new ExtractMethodObjectProcessor(getProject(), getEditor(), method.getBody().getStatements(), "InnerClass");
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
ExtractMethodObjectProcessor.MyExtractMethodProcessor extractProcessor = processor.getExtractProcessor();
    processor.setCreateInnerClass(createInnerClass);
    extractProcessor.setShowErrorDialogs(false);
    extractProcessor.prepare();
    extractProcessor.testPrepare();

    Application.get().runWriteAction(() -> ExtractMethodObjectHandler.run(getProject(), getEditor(), processor, extractProcessor));

    checkResultByFile("/refactoring/extractMethodObject/" + testName + ".java" + ".after");
  }

  public void testStatic() throws Exception {
    doTest();
  }

  public void testStaticTypeParams() throws Exception {
    doTest();
  }

  public void testStaticTypeParamsReturn() throws Exception {
    doTest();
  }

  public void testTypeParamsReturn() throws Exception {
    doTest();
  }

  public void testTypeParams() throws Exception {
    doTest();
  }

  public void testMethodInHierarchy() throws Exception {
    doTest();
  }

  public void testQualifier() throws Exception {
    doTest();
  }

  public void testVarargs() throws Exception {
    doTest();
  }

  public void testFieldUsage() throws Exception {
    doTest();
  }

  public void testMethodInHierarchyReturn() throws Exception {
    doTest();
  }

  public void testStaticTypeParamsReturnNoDelete() throws Exception {
    doTest();
  }

  public void testStaticTypeParamsRecursive() throws Exception {
    doTest();
  }

  public void testRecursion() throws Exception {
    doTest();
  }

  public void testWrapWithObject() throws Exception {
    doTest(false);
  }

  public void testWrapWithObjectRecursive() throws Exception {
    doTest(false);
  }
  
  public void testWithPrivateMethodUsed() throws Exception {
    doTest();
  }
  
  public void testWithPrivateMethodUsed1() throws Exception {
    doTest();
  }

  public void testWithPrivateMethodWhichCantBeMoved() throws Exception {
    doTest();
  }
}
