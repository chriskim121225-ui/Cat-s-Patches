package app.template.extension.extension;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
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
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class SplitTunnelingSearchHook {
    private static final String TAG = "CatSplitSearch";
    private static volatile String currentQuery = "";
    private static volatile WeakReference<Object> latestTh9Ref = new WeakReference<>(null);
    private static final ConcurrentHashMap<Class<?>, List<Field>> FIELD_CACHE = new ConcurrentHashMap<>();
    private static final WeakHashMap<Object, List<?>[]> ORIGINAL_TH9_LISTS = new WeakHashMap<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static Object composeTickState;
    private static Method stateGetValue;
    private static Method stateSetValue;
    private static Object snapshotCompanion;
    private static Method sendApplyNotifications;
    private static int tickCounter = 0;

    static {
        try {
            Class<?> snapshotStateKt = Class.forName("androidx.compose.runtime.SnapshotStateKt");
            for (Method m : snapshotStateKt.getDeclaredMethods()) {
                if (m.getName().equals("mutableStateOf") && m.getParameterCount() == 2) {
                    Method policyMethod = snapshotStateKt.getDeclaredMethod("structuralEqualityPolicy");
                    Object policy = policyMethod.invoke(null);
                    composeTickState = m.invoke(null, 0, policy);
                    break;
                }
            }
            if (composeTickState != null) {
                stateGetValue = composeTickState.getClass().getMethod("getValue");
                stateSetValue = composeTickState.getClass().getMethod("setValue", Object.class);
            }

            Class<?> snapshotClass = Class.forName("androidx.compose.runtime.snapshots.Snapshot");
            Field companionField = snapshotClass.getDeclaredField("Companion");
            companionField.setAccessible(true);
            snapshotCompanion = companionField.get(null);
            if (snapshotCompanion != null) {
                sendApplyNotifications = snapshotCompanion.getClass().getMethod("sendApplyNotifications");
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to init Compose SnapshotState", t);
        }
    }

    private SplitTunnelingSearchHook() {}

    public static void clear() {
        currentQuery = "";
        latestTh9Ref = new WeakReference<>(null);
        ORIGINAL_TH9_LISTS.clear();
    }

    public static void captureRecomposeScope(Object scope) {}

    public static void onLazyListRender() {
        try {
            if (composeTickState != null && stateGetValue != null) {
                stateGetValue.invoke(composeTickState);
            }
        } catch (Throwable ignored) {}
    }

    public static void onRenderSplitTunnelState(Object th9Obj, Object composerObj) {
        onLazyListRender();
        if (th9Obj != null) {
            latestTh9Ref = new WeakReference<>(th9Obj);
            applyFilterToTh9(th9Obj);
        }
    }

    private static void applyFilterToTh9(Object th9Obj) {
        try {
            Class<?> clazz = th9Obj.getClass();
            Field fieldA = clazz.getDeclaredField("a");
            Field fieldB = clazz.getDeclaredField("b");
            fieldA.setAccessible(true);
            fieldB.setAccessible(true);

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
            if (q == null || q.isEmpty()) {
                if (originals[0] != null) {
                    fieldA.set(th9Obj, originals[0]);
                }
                if (originals[1] != null) {
                    fieldB.set(th9Obj, originals[1]);
                }
                return;
            }

            if (originals[0] != null) {
                fieldA.set(th9Obj, filterList(originals[0], q));
            }
            if (originals[1] != null) {
                fieldB.set(th9Obj, filterList(originals[1], q));
            }
        } catch (Throwable t) {
            Log.e(TAG, "applyFilterToTh9 failed", t);
        }
    }

    private static void triggerComposeRecomposition() {
        Object latest = latestTh9Ref.get();
        if (latest != null) {
            applyFilterToTh9(latest);
        }
        for (Object th9Obj : new ArrayList<>(ORIGINAL_TH9_LISTS.keySet())) {
            if (th9Obj != null && th9Obj != latest) {
                applyFilterToTh9(th9Obj);
            }
        }

        try {
            if (composeTickState != null && stateSetValue != null) {
                tickCounter++;
                stateSetValue.invoke(composeTickState, tickCounter);
            }
            if (snapshotCompanion != null && sendApplyNotifications != null) {
                sendApplyNotifications.invoke(snapshotCompanion);
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to notify Compose Snapshot", t);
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
                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                triggerComposeRecomposition();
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
}