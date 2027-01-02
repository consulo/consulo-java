/*
 * Copyright 2003-2005 Dave Griffith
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
package com.intellij.java.impl.ipp.comment;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiElementFactory;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class MoveCommentToSeparateLineIntention extends Intention {
    @Override
    public String getId() {
        return "java.MoveCommentToSeparateLineIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupComments()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.moveCommentToSeparateLineDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.moveCommentToSeparateLineBefore(),
            JavaIntentionLocalize.moveCommentToSeparateLineAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.moveCommentToSeparateLineIntentionName();
    }

    protected PsiElementPredicate getElementPredicate() {
        return new CommentOnLineWithSourcePredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiComment selectedComment = (PsiComment) element;
        PsiElement elementToCheck = selectedComment;
        PsiWhiteSpace whiteSpace;
        while (true) {
            elementToCheck = PsiTreeUtil.prevLeaf(elementToCheck);
            if (elementToCheck == null) {
                return;
            }
            if (isLineBreakWhiteSpace(elementToCheck)) {
                whiteSpace = (PsiWhiteSpace) elementToCheck;
                break;
            }
        }
        PsiElement copyWhiteSpace = whiteSpace.copy();
        PsiElement parent = whiteSpace.getParent();
        assert parent != null;
        PsiManager manager = selectedComment.getManager();
        PsiElementFactory factory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
        String commentText = selectedComment.getText();
        PsiComment newComment =
            factory.createCommentFromText(commentText, parent);
        PsiElement insertedComment = parent
            .addBefore(newComment, whiteSpace);
        parent.addBefore(copyWhiteSpace, insertedComment);

        selectedComment.delete();
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(manager.getProject());
        codeStyleManager.reformat(insertedComment);
    }

    private static boolean isLineBreakWhiteSpace(PsiElement element) {
        if (!(element instanceof PsiWhiteSpace)) {
            return false;
        }
        String text = element.getText();
        return containsLineBreak(text);
    }

    private static boolean containsLineBreak(String text) {
        return text.indexOf((int) '\n') >= 0 || text.indexOf((int) '\r') >= 0;
    }
}
