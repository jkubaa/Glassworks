package app.glassworks.extension.tidal.player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Copies Square Market's button styles without their background. The classes are obfuscated, so
 * they are read by shape: their instance fields, sorted by name, match their constructor's
 * parameters, and the background is at a known position (the 2nd for icon buttons, the 6th for
 * text buttons).
 */
final class IconButtonStyles {

    /** Background position in the icon button style. */
    static final int ICON_BUTTON = 1;
    /** Background position in the text button style. */
    static final int TEXT_BUTTON = 5;

    /** One resolved style class. */
    private static final class Shape {
        final Constructor<?> constructor;
        final Field[] fields;

        Shape(Constructor<?> constructor, Field[] fields) {
            this.constructor = constructor;
            this.fields = fields;
        }
    }

    private static final java.util.Map<Class<?>, Shape> SHAPES = new java.util.HashMap<>();

    private IconButtonStyles() {
    }

    static synchronized Object withoutBackground(Object style, int backgroundIndex)
            throws ReflectiveOperationException {
        Class<?> type = style.getClass();
        Shape shape = SHAPES.get(type);
        if (shape == null) {
            shape = resolve(type, backgroundIndex);
            SHAPES.put(type, shape);
        }
        Field[] fields = shape.fields;
        Object[] args = new Object[fields.length];
        for (int i = 0; i < fields.length; i++) {
            args[i] = i == backgroundIndex ? null : fields[i].get(style);
        }
        return shape.constructor.newInstance(args);
    }

    private static Shape resolve(Class<?> type, int backgroundIndex) throws ReflectiveOperationException {
        List<Field> instanceFields = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                instanceFields.add(field);
            }
        }
        instanceFields.sort(Comparator.comparing(Field::getName));
        Field[] sorted = instanceFields.toArray(new Field[0]);

        Constructor<?> match = null;
        for (Constructor<?> candidate : type.getDeclaredConstructors()) {
            Class<?>[] parameters = candidate.getParameterTypes();
            if (parameters.length != sorted.length) {
                continue;
            }
            boolean same = true;
            for (int i = 0; i < parameters.length; i++) {
                if (parameters[i] != sorted[i].getType()) {
                    same = false;
                    break;
                }
            }
            if (same) {
                match = candidate;
                break;
            }
        }
        if (match == null || sorted.length <= backgroundIndex
                || sorted[backgroundIndex].getType().isPrimitive()
                || sorted[backgroundIndex].getType() == String.class) {
            throw new NoSuchMethodException("No matching constructor in " + type.getName()
                    + " for fields " + Arrays.toString(sorted));
        }
        match.setAccessible(true);
        for (Field field : sorted) {
            field.setAccessible(true);
        }
        return new Shape(match, sorted);
    }
}
