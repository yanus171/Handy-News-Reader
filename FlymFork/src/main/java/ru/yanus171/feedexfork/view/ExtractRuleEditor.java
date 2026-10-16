package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.utils.PrefUtils.CATEGORY_EXTRACT_RULES;
import static ru.yanus171.feedexfork.utils.PrefUtils.CONTENT_TEXT_ROOT_EXTRACT_RULES;
import static ru.yanus171.feedexfork.utils.PrefUtils.DATE_EXTRACT_RULES;

import android.app.AlertDialog;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.regex.Pattern;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.utils.ArticleTextExtractor;
import ru.yanus171.feedexfork.utils.HtmlUtils;
import ru.yanus171.feedexfork.utils.NetworkUtils;
import ru.yanus171.feedexfork.utils.PrefUtils;
import ru.yanus171.feedexfork.utils.Theme;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * Диалог настройки правил извлечения контента статьи (полный текст,
 * категория, дата) и скрытия/показа CSS-классов. Результат сохраняется
 * в preferences; после правки вызывается {@link WebEntryView#UpdateTags()}.
 */
class ExtractRuleEditor {

    private final WebEntryView mView;

    ExtractRuleEditor(WebEntryView view) {
        mView = view;
    }

    void openTagMenu(final String className, final String baseUrl, final String paramValue) {
        final Context context = mView.getContext();
        ScrollView scroll = new ScrollView(context);
        final LinearLayout parent = new LinearLayout(context);
        parent.setOrientation(LinearLayout.VERTICAL);
        parent.setGravity(Gravity.CENTER);
        UiUtils.AddText(parent, null, context.getString(R.string.open_tag_menu_hint)).setTextColor(Theme.GetTextColorReadInt());
        final RadioGroup groupUrl = new RadioGroup(context);
        parent.addView(groupUrl);
        int id = 0;
        String keyUrl = baseUrl.replaceAll("http.+?//", "").replaceAll("www.", "");
        if (!keyUrl.endsWith("/"))
            keyUrl = keyUrl + "/";
        while (keyUrl.contains("/")) {
            keyUrl = keyUrl.substring(0, keyUrl.lastIndexOf("/"));
            id++;
            RadioButton btn = new RadioButton(context);
            btn.setText(keyUrl);
            btn.setTag(keyUrl);
            btn.setId(id);
            groupUrl.addView(btn);
            btn.setChecked(true);
        }

        scroll.addView(parent);
        scroll.setPadding(0, 0, 0, 20);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setView(scroll);
        builder.setTitle(context.getString(R.string.open_tag_menu_dialog_title) + className);

        final AlertDialog dialog = builder.show();
        AddActionButton(parent, R.string.setFullTextRoot, view -> {
            setFullTextRoot(GetSelectedUrlPart(groupUrl), className);
            dialog.dismiss();
        });
        AddActionButton(parent, paramValue.equals("hide") ? R.string.hide : R.string.show, view -> {
            if (paramValue.equals("hide"))
                removeClass(className);
            else if (paramValue.equals("show"))
                returnClass(className);
            dialog.dismiss();
        });
        AddActionButton(parent, R.string.set_category, view -> {
            setCategory(GetSelectedUrlPart(groupUrl), className);
            dialog.dismiss();
        });
        AddActionButton(parent, R.string.set_date, view -> {
            setDate(GetSelectedUrlPart(groupUrl), className);
            dialog.dismiss();
        });
        AddActionButton(parent, R.string.copyClassNameToClipboard, view -> {
            copyToClipboard(className);
            dialog.dismiss();
        });
        AddActionButton(parent, android.R.string.cancel, view -> dialog.dismiss());
    }

    void UpdateTags() {
        final int status = Status().Start(mView.getContext().getString(R.string.last_update), true);
        WebEntryContent content = new WebEntryContent(ArticleTextExtractor.mLastLoadedAllDoc,
                NetworkUtils.getUrlDomain(mView.mEntryLink), mView.mEntryLink);
        final String data = content.generateHtml();
        synchronized (mView.mWebView) {
            mView.mData = data;
        }
        mView.LoadData( true );
        Status().End(status);
    }

    private void AddActionButton(LinearLayout parent, int captionID, View.OnClickListener listener) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(20, 20, 20, 20);
        lp.gravity = Gravity.CENTER;
        TextView view = UiUtils.AddText(parent, lp, mView.getContext().getString(captionID));
        view.setBackgroundResource(R.drawable.btn_background);
        view.setOnClickListener(listener);
    }

    private String GetSelectedUrlPart(RadioGroup groupUrl) {
        return (String) groupUrl.findViewById(groupUrl.getCheckedRadioButtonId()).getTag();
    }

    private void copyToClipboard(String text) {
        ((android.text.ClipboardManager) mView.getContext().getSystemService(Context.CLIPBOARD_SERVICE)).setText(text);
        Toast.makeText(mView.getContext(),
                mView.getContext().getString(R.string.text_was_copied_to_clipboard) + ": " + text,
                Toast.LENGTH_LONG).show();
    }

    private void setFullTextRoot(String baseUrl, String className) {
        setClassObject(baseUrl, className, CONTENT_TEXT_ROOT_EXTRACT_RULES,
                mView.getContext().getString(R.string.full_text_root_default));
    }

    private void setCategory(String baseUrl, String className) {
        setClassObject(baseUrl, className, CATEGORY_EXTRACT_RULES, "");
    }

    private void setDate(String baseUrl, String className) {
        setClassObject(baseUrl, className, DATE_EXTRACT_RULES, "");
    }

    private void setClassObject(String baseUrl, String className, String prefKey, String defaultPrefValue) {
        ArrayList<String> ruleList = HtmlUtils.Split(PrefUtils.getString(prefKey, defaultPrefValue),
                Pattern.compile("\\n|\\s"));
        int index = -1;
        for (int i = 0; i < ruleList.size(); i++) {
            final String line = ruleList.get(i);
            final String[] list1 = line.split(":");
            final String url = list1[0];
            if (url.equals(baseUrl)) {
                index = i;
                break;
            }
        }
        final String newRule = baseUrl + ":class=" + className;
        if (index != -1)
            ruleList.remove(index);
        ruleList.add(0, newRule);
        PrefUtils.putStringCommit(prefKey, TextUtils.join("\n", ruleList));
        ActionAfterRulesEditing();
    }

    void removeClass(String className) {
        final String oldPref = PrefUtils.getString(PrefUtils.GLOBAL_CLASS_LIST_TO_REMOVE_FROM_ARTICLE_TEXT, "");
        if (!PrefUtils.GetRemoveClassList().contains(className)) {
            PrefUtils.putStringCommit(PrefUtils.GLOBAL_CLASS_LIST_TO_REMOVE_FROM_ARTICLE_TEXT, oldPref + "\n" + className);
        }
        ActionAfterRulesEditing();
    }

    void returnClass(String classNameList) {
        final ArrayList<String> list = PrefUtils.GetRemoveClassList();
        boolean needRefresh = false;
        for (String className : TextUtils.split(classNameList, " "))
            if (list.contains(className)) {
                needRefresh = true;
                list.remove(className);
            }
        if (needRefresh)
            PrefUtils.putStringCommit(PrefUtils.GLOBAL_CLASS_LIST_TO_REMOVE_FROM_ARTICLE_TEXT, TextUtils.join("\n", list));
        ActionAfterRulesEditing();
    }

    private void ActionAfterRulesEditing() {
        UiUtils.RunOnGuiThread(this::UpdateTags);
    }
}
