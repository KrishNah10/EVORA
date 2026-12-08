import { ScrollView, StyleSheet } from 'react-native';
import { EmptyState } from '../../components/feedback';
import { colors, layout, spacing } from '../../theme';

export default function StationsTab() {
  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <EmptyState
        title="Charging Stations"
        description="Public station discovery and offline cache viewer."
      />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.md },
});
