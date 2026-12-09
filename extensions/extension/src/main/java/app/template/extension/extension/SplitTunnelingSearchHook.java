package app.template.extension.extension;

import android.app.Activity;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

public final class SplitTunnelingSearchHook {
    private static volatile String currentQuery = "";

    private SplitTunnelingSearchHook() {}

    public static void clear() {
        currentQuery = "";
    }

    public static void attachSearchOverlay(Activity activity) {
        if (activity == null) return;
        clear();

        activity.runOnUiThread(() -> {
            try {
                ViewGroup root = activity.findViewById(android.R.id.content);
                if (root == null || root.findViewWithTag("cat_split_search_bar") != null) return;

                EditText searchBox = new EditText(activity);
                searchBox.setTag("cat_split_search_bar");
                searchBox.setHint("앱 이름 또는 패키지명 검색...");
                searchBox.setTextColor(Color.WHITE);
                searchBox.setHintTextColor(Color.LTGRAY);
                searchBox.setTextSize(14f);
                searchBox.setSingleLine(true);
                searchBox.setBackgroundColor(Color.parseColor("#CC1E1E2E"));
                searchBox.setPadding(36, 24, 36, 24);

                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                );
                params.gravity = Gravity.TOP;
                float density = activity.getResources().getDisplayMetrics().density;
                params.topMargin = (int) (64 * density);
                params.leftMargin = (int) (16 * density);
                params.rightMargin = (int) (16 * density);

                searchBox.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        currentQuery = (s != null) ? s.toString().trim().toLowerCase() : "";
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });

                root.addView(searchBox, params);
            } catch (Throwable ignored) {}
        });
    }

    public static Object filterUiRows(Object rowsObj) {
        if (!(rowsObj instanceof List<?> rows) || rows.isEmpty()) return rowsObj;
        String q = currentQuery;
        if (q == null || q.isEmpty()) return rowsObj;

        Object sample = null;
        for (Object item : rows) {
            if (item != null) {
                sample = item;
                break;
            }
        }
        if (sample == null) return rowsObj;

        List<Field> stringFields = new ArrayList<>();
        for (Field f : sample.getClass().getDeclaredFields()) {
            if (f.getType() == String.class) {
                f.setAccessible(true);
                stringFields.add(f);
            }
        }
        if (stringFields.isEmpty()) return rowsObj;

        List<Object> filtered = new ArrayList<>();
        for (Object item : rows) {
            if (item == null) continue;
            boolean matched = false;
            for (Field f : stringFields) {
                try {
                    String val = (String) f.get(item);
                    if (val != null && val.toLowerCase().contains(q)) {
                        matched = true;
                        break;
                    }
                } catch (IllegalAccessException ignored) {}
            }
            if (matched) {
                filtered.add(item);
            }
        }
        return filtered;
    }
}