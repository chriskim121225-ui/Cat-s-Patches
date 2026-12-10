package app.template.extension.extension;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class SplitTunnelingSearchHook {
    private static volatile String currentQuery = "";
    private static final ConcurrentHashMap<Class<?>, List<Field>> FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private SplitTunnelingSearchHook() {}

    public static void clear() {
        currentQuery = "";
    }

    public static void attachSearchOverlay(Activity activity) {
        if (activity == null) return;
        clear();

        View decorView = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (decorView == null) return;

        decorView.post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            try {
                ViewGroup root = activity.findViewById(android.R.id.content);
                if (root == null) {
                    if (decorView instanceof ViewGroup) {
                        root = (ViewGroup) decorView;
                    } else {
                        return;
                    }
                }
                if (root.findViewWithTag("cat_split_search_bar") != null) return;

                float density = activity.getResources().getDisplayMetrics().density;

                EditText searchBox = new EditText(activity);
                searchBox.setTag("cat_split_search_bar");
                searchBox.setHint("앱 이름 또는 패키지명 검색...");
                searchBox.setTextColor(Color.WHITE);
                searchBox.setHintTextColor(Color.parseColor("#B0B8C4"));
                searchBox.setTextSize(14f);
                searchBox.setSingleLine(true);
                searchBox.setFocusable(true);
                searchBox.setFocusableInTouchMode(true);
                searchBox.setClickable(true);
                searchBox.setElevation(24f * density);

                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#F21E1E2E"));
                bg.setCornerRadius(12f * density);
                bg.setStroke((int) (1.5f * density), Color.parseColor("#6D4AFF"));
                searchBox.setBackground(bg);

                int padH = (int) (14 * density);
                int padV = (int) (10 * density);
                searchBox.setPadding(padH, padV, padH, padV);

                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                );
                params.gravity = Gravity.TOP;
                params.topMargin = (int) (108 * density);
                params.leftMargin = (int) (16 * density);
                params.rightMargin = (int) (16 * density);

                searchBox.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        currentQuery = (s != null) ? s.toString().trim().toLowerCase() : "";
                        MAIN_HANDLER.post(() -> {
                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                decorView.requestLayout();
                                decorView.invalidate();
                            }
                        });
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });

                root.addView(searchBox, params);
                searchBox.bringToFront();
            } catch (Throwable ignored) {}
        });
    }

    private static List<Field> getStringFields(Class<?> clazz) {
        return FIELD_CACHE.computeIfAbsent(clazz, c -> {
            List<Field> list = new ArrayList<>();
            for (Class<?> cur = c; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (Field f : cur.getDeclaredFields()) {
                    if (f.getType() == String.class) {
                        f.setAccessible(true);
                        list.add(f);
                    }
                }
            }
            return list.isEmpty() ? Collections.emptyList() : list;
        });
    }

    private static boolean matchesQuery(Object item, String q) {
        if (item == null) return false;
        if (item instanceof CharSequence) {
            return item.toString().toLowerCase().contains(q);
        }
        List<Field> fields = getStringFields(item.getClass());
        for (Field f : fields) {
            try {
                String val = (String) f.get(item);
                if (val != null && val.toLowerCase().contains(q)) {
                    return true;
                }
            } catch (IllegalAccessException ignored) {}
        }
        // 중첩 객체(예: u45 내부의 앱 정보 모델) 안의 String 필드도 한 단계 검사
        for (Field f : item.getClass().getDeclaredFields()) {
            if (f.getType() == String.class || f.getType().isPrimitive()) continue;
            f.setAccessible(true);
            try {
                Object nested = f.get(item);
                if (nested != null && nested != item) {
                    for (Field nf : getStringFields(nested.getClass())) {
                        String val = (String) nf.get(nested);
                        if (val != null && val.toLowerCase().contains(q)) {
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static List<?> filterList(List<?> rows, String q) {
        if (rows == null || rows.isEmpty() || q == null || q.isEmpty()) return rows;
        List<Object> filtered = new ArrayList<>(rows.size());
        for (Object item : rows) {
            if (matchesQuery(item, q)) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    public static Object filterUiRows(Object obj) {
        if (obj == null) return null;
        String q = currentQuery;
        if (q == null || q.isEmpty()) return obj;

        if (obj instanceof List<?> rows) {
            return filterList(rows, q);
        }

        // th9 같은 상태 컨테이너 객체 내부의 List 필드(예: th9.a 선택 앱, th9.b 미선택 앱)를 필터링
        Class<?> clazz = obj.getClass();
        for (Field f : clazz.getDeclaredFields()) {
            if (List.class.isAssignableFrom(f.getType()) && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                try {
                    Object val = f.get(obj);
                    if (val instanceof List<?> listVal) {
                        f.set(obj, filterList(listVal, q));
                    }
                } catch (Throwable ignored) {}
            }
        }
        return obj;
    }
}