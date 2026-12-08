import { ScrollView, StyleSheet } from 'react-native';
import { EmptyState } from '../../components/feedback';
import { colors, layout, spacing } from '../../theme';

export default function PlannerTab() {
  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <EmptyState
        title="Journey Planner"
        description="Transient planner state and offline draft storage will initialize here."
      />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.md },
});
