import { StyleSheet, Text, View } from 'react-native';

export function StatusScreen() {
  return (
    <View style={styles.container}>
      <View style={styles.card}>
        <Text style={styles.badge}>PHASE 0 · STEP 4</Text>
        <Text style={styles.title}>EVORA</Text>
        <Text style={styles.subtitle}>
          Offline-First Agentic EV Journey Planner
        </Text>
        <View style={styles.divider} />
        <View style={styles.statusRow}>
          <View style={styles.statusDot} />
          <Text style={styles.statusText}>Foundation Ready</Text>
        </View>
        <Text style={styles.caption}>
          Mobile workspace initialized with Expo + TypeScript. Core routing,
          maps, and EV services will be integrated in Phase 1+.
        </Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: '#0F172A',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 24,
  },
  card: {
    width: '100%',
    maxWidth: 400,
    backgroundColor: '#1E293B',
    borderRadius: 16,
    padding: 24,
    borderWidth: 1,
    borderColor: '#334155',
  },
  badge: {
    color: '#38BDF8',
    fontSize: 12,
    fontWeight: '700',
    letterSpacing: 1.2,
    marginBottom: 8,
  },
  title: {
    color: '#F8FAFC',
    fontSize: 32,
    fontWeight: '800',
    letterSpacing: 1,
  },
  subtitle: {
    color: '#94A3B8',
    fontSize: 15,
    marginTop: 6,
    lineHeight: 22,
  },
  divider: {
    height: 1,
    backgroundColor: '#334155',
    marginVertical: 20,
  },
  statusRow: {
    flexDirection: 'row',
    alignItems: 'center',
    marginBottom: 10,
  },
  statusDot: {
    width: 10,
    height: 10,
    borderRadius: 5,
    backgroundColor: '#22C55E',
    marginRight: 10,
  },
  statusText: {
    color: '#E2E8F0',
    fontSize: 16,
    fontWeight: '600',
  },
  caption: {
    color: '#94A3B8',
    fontSize: 13,
    lineHeight: 20,
  },
});
