package dev.nsc64.ht1;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.DoubleConsumer;

/** Slider over a real [min, max] range (vanilla stores 0..1). */
final class Ht1Slider extends AbstractSliderButton {
    private final Component label;
    private final double min;
    private final double max;
    private final DoubleConsumer setter;

    Ht1Slider(int x, int y, int width, int height,
              Component label, double min, double max, double value, DoubleConsumer setter) {
        super(x, y, width, height, label, normalize(value, min, max));
        this.label = label;
        this.min = min;
        this.max = max;
        this.setter = setter;
        updateMessage();
    }

    private static double normalize(double value, double min, double max) {
        if (max <= min) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, (value - min) / (max - min)));
    }

    double realValue() {
        return min + this.value * (max - min);
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.literal(String.format(Locale.ROOT, "%s: %.2f", label.getString(), realValue())));
    }

    @Override
    protected void applyValue() {
        setter.accept(realValue());
    }
}
