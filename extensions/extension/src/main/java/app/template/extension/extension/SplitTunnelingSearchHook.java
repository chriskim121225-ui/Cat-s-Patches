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
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class SplitTunnelingSearchHook {
    private static volatile String currentQuery = "";
    private static final ConcurrentHashMap<Class<?>, List<Field>> FIELD_CACHE = new ConcurrentHashMap<>();
    private static final WeakHashMap<Object, List<?>[]> ORIGINAL_TH9_LISTS = new WeakHashMap<>();
    private static final WeakHashMap<Object, List<?>> ORIGINAL_PH9_LISTS = new WeakHashMap<>();
    private static final Set<WeakReference<Object>> RECOMPOSE_SCOPES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private SplitTunnelingSearchHook() {}

    public static void clear() {
        currentQuery = "";
        ORIGINAL_TH9_LISTS.clear();
        ORIGINAL_PH9_LISTS.clear();
        RECOMPOSE_SCOPES.clear();
    }

    public static void onRenderSplitTunnelState(Object th9Obj, Object composerObj) {
        if (composerObj != null) {
            try {
                // Compose Composer의 현재 RecomposeScope(s() 메서드) 캡처
                Method getScope = composerObj.getClass().getMethod("s");
                Object scope = getScope.invoke(composerObj);
                if (scope != null) {
                    RECOMPOSE_SCOPES.add(new WeakReference<>(scope));
                }
            } catch (Throwable ignored) {}
        }

        if (th9Obj == null) return;
        applyFilterToTh9(th9Obj);
    }

    private static void applyFilterToTh9(Object th9Obj) {
        try {
            Class<?> clazz = th9Obj.getClass();
            Field fieldA = clazz.getDeclaredField("a");
            Field fieldB = clazz.getDeclaredField("b");
            Field fieldC = clazz.getDeclaredField("c");
            fieldA.setAccessible(true);
            fieldB.setAccessible(true);
            fieldC.setAccessible(true);

            List<?>[] originals = ORIGINAL_TH9_LISTS.get(th9Obj);
            if (originals == null) {
                Object rawA = fieldA.get(th9Obj);
                Object rawB = fieldB.get(th9Obj);
                originals = new List<?>[] {
                    (rawA instanceof List<?> la) ? new ArrayList<>(la) : null,
                    (rawB instanceof List<?> lb) ? new ArrayList<>(lb) : null
                };
                ORIGINAL_TH9_LISTS.put(th9Obj, originals);
            }

            String q = currentQuery;
            if (originals[0] != null) {
                fieldA.set(th9Obj, (q == null || q.isEmpty()) ? originals[0] : filterList(originals[0], q));
            }
            if (originals[1] != null) {
                fieldB.set(th9Obj, (q == null || q.isEmpty()) ? originals[1] : filterList(originals[1], q));
            }

            // th9.c가 ph9(시스템 앱 로딩 완료 리스트 보관 객체)인 경우 ph9.a도 필터링
            Object stateC = fieldC.get(th9Obj);
            if (stateC != null && stateC.getClass().getName().equals("ph9")) {
                Field ph9FieldA = stateC.getClass().getDeclaredField("a");
                ph9FieldA.setAccessible(true);
                List<?> origC = ORIGINAL_PH9_LISTS.get(stateC);
                if (origC == null) {
                    Object rawC = ph9FieldA.get(stateC);
                    if (rawC instanceof List<?> lc) {
                        origC = new ArrayList<>(lc);
                        ORIGINAL_PH9_LISTS.put(stateC, origC);
                    }
                }
                if (origC != null) {
                    ph9FieldA.set(stateC, (q == null || q.isEmpty()) ? origC : filterList(origC, q));
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void triggerComposeRecomposition() {
        for (Object th9Obj : new ArrayList<>(ORIGINAL_TH9_LISTS.keySet())) {
            if (th9Obj != null) {
                applyFilterToTh9(th9Obj);
            }
        }
        for (WeakReference<Object> ref : new ArrayList<>(RECOMPOSE_SCOPES)) {
            Object scope = ref.get();
            if (scope == null) continue;
            try {
                Method invalidateMethod = scope.getClass().getMethod("invalidate");
                invalidateMethod.invoke(scope);
            } catch (Throwable ignored) {}
        }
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
                            triggerComposeRecomposition();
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
        for (Field f : item.getClass().getDeclaredFields()) {
            if (f.getType() == String.class || f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) {
                continue;
            }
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
        return obj;
    }
}