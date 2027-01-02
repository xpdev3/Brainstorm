package brainstorm.prism.android;

/**
 * The second widget: the year, not the minute.
 *
 * <p>Same provider, different page — {@link PrismWidgetProvider} already knows how to find its
 * cards, rasterise a frame and keep the alarm alive; all this adds is which page of the renderer to
 * draw. The card shows the share of the year gone in the ring, the year under it and the plan's
 * week beneath that, so a glance at the home screen answers "how much of 2027 is left".</p>
 */
public class YearWidgetProvider extends PrismWidgetProvider {

    @Override
    int page() {
        return PrismFrame.YEAR;
    }
}
