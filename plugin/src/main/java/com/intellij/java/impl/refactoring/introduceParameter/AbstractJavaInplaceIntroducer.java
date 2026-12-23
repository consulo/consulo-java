package com.intellij.java.impl.refactoring.introduceParameter;

import com.intellij.java.impl.codeInsight.intention.impl.TypeExpression;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.document.RangeMarker;
import consulo.language.Language;
import consulo.language.editor.completion.lookup.LookupElement;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.refactoring.introduce.inplace.AbstractInplaceIntroducer;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.template.Expression;
import consulo.language.editor.template.ExpressionContext;
import consulo.language.editor.template.Result;
import consulo.language.editor.template.TextResult;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiErrorElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.Comparing;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * User: anna
 */
public abstract class AbstractJavaInplaceIntroducer extends AbstractInplaceIntroducer<PsiVariable, PsiExpression> {
  protected TypeSelectorManagerImpl myTypeSelectorManager;
  private @Nullable SuggestedNameInfo mySuggestedNameInfo;

  @RequiredUIAccess
  @RequiredReadAction
  public AbstractJavaInplaceIntroducer(
    Project project,
    Editor editor,
    PsiExpression expr,
    PsiVariable localVariable,
    PsiExpression[] occurrences,
    TypeSelectorManagerImpl typeSelectorManager,
    String title
  ) {
    super(project, getEditor(editor, expr), expr, localVariable, occurrences, title, JavaFileType.INSTANCE);
    myTypeSelectorManager = typeSelectorManager;
  }

  @RequiredReadAction
  private static Editor getEditor(Editor editor, @Nullable PsiExpression expr) {
    return expr != null
      && Comparing.equal(InjectedLanguageManager.getInstance(expr.getProject()).getTopLevelFile(expr), expr.getContainingFile())
      ? EditorWindow.getTopLevelEditor(editor)
      : editor;
  }

  protected abstract PsiVariable createFieldToStartTemplateOn(String[] names, PsiType psiType);
  protected abstract SuggestedNameInfo suggestNames(PsiType defaultType, @Nullable String propName);
  protected abstract VariableKind getVariableKind();

  @Override
  protected String[] suggestNames(boolean replaceAll, @Nullable PsiVariable variable) {
    PsiType defaultType = getType();
    String propertyName = variable != null
      ? JavaCodeStyleManager.getInstance(myProject).variableNameToPropertyName(variable.getName(), VariableKind.LOCAL_VARIABLE)
      : null;
    SuggestedNameInfo suggestedNameInfo =
      DumbService.getInstance(myProject).computeWithAlternativeResolveEnabled(() -> suggestNames(defaultType, propertyName));
    mySuggestedNameInfo = suggestedNameInfo;
    String[] names = suggestedNameInfo.names;
    if (propertyName != null && names.length > 1) {
      JavaCodeStyleManager javaCodeStyleManager = JavaCodeStyleManager.getInstance(myProject);
      String paramName = javaCodeStyleManager.propertyNameToVariableName(propertyName, getVariableKind());
      int idx = ArrayUtil.find(names, paramName);
      if (idx > -1) {
        ArrayUtil.swap(names, 0, idx);
      }
    }
    return names;
  }

  @Override
  protected PsiVariable createFieldToStartTemplateOn(boolean replaceAll, String[] names) {
    myTypeSelectorManager.setAllOccurrences(replaceAll);
    return createFieldToStartTemplateOn(names, getType());
  }

  @Override
  @RequiredUIAccess
  protected void correctExpression() {
    PsiElement parent = getExpr().getParent();
    if (parent instanceof PsiExpressionStatement && parent.getLastChild() instanceof PsiErrorElement) {
      myExpr = ((PsiExpressionStatement)Application.get().runWriteAction(
        (Supplier<PsiElement>)() ->
          parent.replace(JavaPsiFacade.getElementFactory(myProject).createStatementFromText(parent.getText() + ";", parent))
      )).getExpression();
      // postfix templates start introduce in write action
      // so postprocess reformatting aspect doesn't run automatically on write action finish
      PsiDocumentManager.getInstance(myProject).doPostponedOperationsAndUnblockDocument(myEditor.getDocument());
      myEditor.getCaretModel().moveToOffset(myExpr.getTextRange().getStartOffset());
    }
  }

  @Override
  @RequiredReadAction
  public PsiExpression restoreExpression(PsiFile containingFile, PsiVariable psiVariable, RangeMarker marker, String exprText) {
    return restoreExpression(containingFile, psiVariable, JavaPsiFacade.getElementFactory(myProject), marker, exprText);
  }

  @Override
  @RequiredUIAccess
  protected void restoreState(PsiVariable psiField) {
    SmartTypePointer typePointer = SmartTypePointerManager.getInstance(myProject).createSmartTypePointer(getType());
    DumbService.getInstance(myProject).withAlternativeResolveEnabled(() -> super.restoreState(psiField));
    for (PsiExpression occurrence : myOccurrences) {
      if (!occurrence.isValid()) return;
    }
    try {
      myTypeSelectorManager = myExpr != null
        ? new TypeSelectorManagerImpl(myProject, typePointer.getType(), myExpr, myOccurrences)
        : new TypeSelectorManagerImpl(myProject, typePointer.getType(), myOccurrences);
    }
    catch (Exception e) {
      LOG.error(e);
    }
  }

  @Override
  protected void saveSettings(PsiVariable variable) {
    SuggestedNameInfo suggestedNameInfo = mySuggestedNameInfo;
    if (suggestedNameInfo != null) {
      suggestedNameInfo.nameChosen(variable.getName());
    }
    TypeSelectorManagerImpl.typeSelected(variable.getType(), getType());
    myTypeSelectorManager = null;
  }

  public PsiType getType() {
    return myTypeSelectorManager.getDefaultType();
  }

  @RequiredReadAction
  public static String[] appendUnresolvedExprName(String[] names, PsiExpression expr) {
    if (expr instanceof PsiReferenceExpression referenceExpression && referenceExpression.resolve() == null) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String name = expr.getText();
      if (PsiNameHelper.getInstance(expr.getProject()).isIdentifier(name, LanguageLevel.HIGHEST)) {
        names = ArrayUtil.mergeArrays(new String[]{name}, names);
      }
    }
    return names;
  }

  @RequiredReadAction
  @Nullable
  public static PsiExpression restoreExpression(
    PsiFile containingFile,
    PsiVariable psiVariable,
    PsiElementFactory elementFactory,
    RangeMarker marker, String exprText
  ) {
    if (exprText == null) return null;
    if (psiVariable == null || !psiVariable.isValid()) return null;
    PsiElement refVariableElement = containingFile.findElementAt(marker.getStartOffset());
    PsiElement refVariableElementParent = refVariableElement != null ? refVariableElement.getParent() : null;
    PsiElement expression = refVariableElement instanceof PsiKeyword && refVariableElementParent instanceof PsiNewExpression newExpression
      ? newExpression
      : refVariableElementParent instanceof PsiParenthesizedExpression parenthesizedExpression
        ? parenthesizedExpression.getExpression()
        : PsiTreeUtil.getParentOfType(refVariableElement, PsiJavaCodeReferenceElement.class);
    if (expression instanceof PsiJavaCodeReferenceElement referenceElement && !(expression.getParent() instanceof PsiMethodCallExpression)) {
      String referenceName = referenceElement.getReferenceName();
      if (referenceElement.resolve() == psiVariable || Comparing.strEqual(psiVariable.getName(), referenceName)
        || Comparing.strEqual(exprText, referenceName)) {
        return (PsiExpression)expression.replace(elementFactory.createExpressionFromText(exprText, psiVariable));
      }
    }
    if (expression == null) {
      expression = PsiTreeUtil.getParentOfType(refVariableElement, PsiExpression.class);
    }
    while (expression instanceof PsiReferenceExpression || expression instanceof PsiMethodCallExpression) {
      PsiElement parent = expression.getParent();
      if (parent instanceof PsiMethodCallExpression methodCallExpression) {
        if (parent.getText().equals(exprText)) return methodCallExpression;
      }
      if (parent instanceof PsiExpression parentExpression) {
        expression = parent;
        if (expression.getText().equals(exprText)) {
          return parentExpression;
        }
      }
      else if (expression instanceof PsiReferenceExpression) {
        return null;
      }
      else {
        break;
      }
    }
    if (expression instanceof PsiExpression psiExpression && expression.isValid() && expression.getText().equals(exprText)) {
      return psiExpression;
    }

    if (refVariableElementParent instanceof PsiExpression parentExpression && refVariableElementParent.getText().equals(exprText)) {
      return parentExpression;
    }

    if (expression == null
      && refVariableElement instanceof PsiIdentifier
      && refVariableElementParent instanceof PsiJavaCodeReferenceElement
      && refVariableElement.getText().equals(psiVariable.getName())) {
      // E.g. "this.x y = z;" is parsed as two expression statements
      // but "a.x y = z;" is parsed as declaration of variable y of type a.x,
      // so 'a' is not a reference to the variable 'a' but a type reference
      return (PsiExpression)refVariableElementParent.replace(elementFactory.createExpressionFromText(exprText, psiVariable));
    }

    return null;
  }

  /**
   * The name the user typed, when it is a valid identifier, or the first suggested one.
   */
  protected String chooseName(String[] names, Language language) {
    String inputName = getInputName();
    if (inputName != null && !isIdentifier(inputName, language)) {
      inputName = null;
    }
    return inputName != null ? inputName : names[0];
  }

  public static Expression createExpression(final TypeExpression expression, final String defaultType) {
    return new Expression() {
      @Override
      public Result calculateResult(ExpressionContext context) {
        return new TextResult(defaultType);
      }

      @Override
      public Result calculateQuickResult(ExpressionContext context) {
        return new TextResult(defaultType);
      }

      @Override
      public LookupElement[] calculateLookupItems(ExpressionContext context) {
        return expression.calculateLookupItems(context);
      }

      @Override
      public String getAdvertisingText() {
        return null;
      }
    };
  }
}
