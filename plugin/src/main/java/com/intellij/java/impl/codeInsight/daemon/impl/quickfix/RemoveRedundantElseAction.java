/*
 * Copyright 2000-2009 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.psi.controlFlow.*;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.Language;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author ven
 */
@ExtensionImpl
public class RemoveRedundantElseAction extends ElementIntentionTool {
  private static final Logger LOG = Logger.getInstance(RemoveRedundantElseAction.class);

  @Override
  public String getId() {
    return "java.RemoveRedundantElseAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupControlFlow()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.removeRedundantElseDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.removeRedundantElseBefore(),
      JavaIntentionLocalize.removeRedundantElseAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.removeRedundantElseFix();
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    if (element instanceof PsiKeyword &&
        element.getParent() instanceof PsiIfStatement &&
        PsiKeyword.ELSE.equals(element.getText())) {
      PsiIfStatement ifStatement = (PsiIfStatement) element.getParent();
      if (ifStatement.getElseBranch() == null) return null;
      PsiStatement thenBranch = ifStatement.getThenBranch();
      if (thenBranch == null) return null;
      PsiElement block = PsiTreeUtil.getParentOfType(ifStatement, PsiCodeBlock.class);
      if (block != null) {
        while (cantCompleteNormally(thenBranch, block)) {
          thenBranch = getPrevThenBranch(thenBranch);
          if (thenBranch == null) return getName();
        }
        return null;
      }
    }
    return null;
  }

  @Nullable
  private static PsiStatement getPrevThenBranch(PsiElement thenBranch) {
    PsiElement ifStatement = thenBranch.getParent();
    PsiElement parent = ifStatement.getParent();
    if (parent instanceof PsiIfStatement && ((PsiIfStatement) parent).getElseBranch() == ifStatement) {
      return ((PsiIfStatement) parent).getThenBranch();
    }
    return null;
  }

  private static boolean cantCompleteNormally(PsiStatement thenBranch, PsiElement block) {
    try {
      ControlFlow controlFlow = ControlFlowFactory.getInstance(thenBranch.getProject()).getControlFlow(block, LocalsOrMyInstanceFieldsControlFlowPolicy.getInstance());
      int startOffset = controlFlow.getStartOffset(thenBranch);
      int endOffset = controlFlow.getEndOffset(thenBranch);
      return startOffset != -1 && endOffset != -1 && !ControlFlowUtil.canCompleteNormally(controlFlow, startOffset, endOffset);
    } catch (AnalysisCanceledException e) {
      return false;
    }
  }

  @Override
  protected void applyFix(IntentionContext context, PsiElement element) {
    if (!FileModificationService.getInstance().preparePsiElementForWrite(element)) return;
    PsiIfStatement ifStatement = (PsiIfStatement) element.getParent();
    LOG.assertTrue(ifStatement != null && ifStatement.getElseBranch() != null);
    PsiStatement elseBranch = ifStatement.getElseBranch();
    if (elseBranch instanceof PsiBlockStatement) {
      PsiElement[] statements = ((PsiBlockStatement) elseBranch).getCodeBlock().getStatements();
      if (statements.length > 0) {
        ifStatement.getParent().addRangeAfter(statements[0], statements[statements.length - 1], ifStatement);
      }
    } else {
      ifStatement.getParent().addAfter(elseBranch, ifStatement);
    }
    ifStatement.getElseBranch().delete();
  }
}
