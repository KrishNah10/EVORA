import { Text } from 'react-native';
import { render, screen } from '@testing-library/react-native';
import {
  AppErrorBoundary,
  EmptyState,
  LoadingState,
  OfflineBanner,
  SyncStatusBadge,
} from '../components/feedback';

describe('Feedback components', () => {
  test('renders LoadingState and EmptyState', async () => {
    const { rerender } = await render(<LoadingState message="Loading specs..." />);
    expect(screen.getByText('Loading specs...')).toBeTruthy();

    await rerender(
      <EmptyState
        title="No Vehicles"
        description="Add a vehicle to plan offline trips."
        actionLabel="Add Vehicle"
        onAction={jest.fn()}
      />,
    );
    expect(screen.getByText('No Vehicles')).toBeTruthy();
    expect(screen.getByText('Add Vehicle')).toBeTruthy();
  });

  test('renders OfflineBanner only when offline', async () => {
    const { rerender } = await render(<OfflineBanner isOnline />);
    expect(screen.queryByText(/Offline/i)).toBeNull();

    await rerender(<OfflineBanner isOnline={false} lastSyncedLabel="cursor 4" />);
    expect(screen.getByText(/Offline · Cached Data/)).toBeTruthy();
    expect(screen.getByText(/cursor 4/)).toBeTruthy();
  });

  test('renders SyncStatusBadge variants cleanly', async () => {
    const { rerender } = await render(
      <SyncStatusBadge pendingCount={0} conflictCount={0} isSyncing={false} authenticated={false} />,
    );
    expect(screen.getByText('Local Only')).toBeTruthy();

    await rerender(
      <SyncStatusBadge pendingCount={2} conflictCount={1} isSyncing={false} authenticated />,
    );
    expect(screen.getByText('1 Sync Conflict')).toBeTruthy();

    await rerender(
      <SyncStatusBadge pendingCount={3} conflictCount={0} isSyncing={false} authenticated />,
    );
    expect(screen.getByText('3 Queued')).toBeTruthy();

    await rerender(
      <SyncStatusBadge pendingCount={0} conflictCount={0} isSyncing={false} authenticated />,
    );
    expect(screen.getByText('Synced')).toBeTruthy();
  });

  test('AppErrorBoundary catches render errors cleanly', async () => {
    const spy = jest.spyOn(console, 'error').mockImplementation(() => {});
    const ThrowingChild = () => {
      throw new Error('Boom');
    };
    await render(
      <AppErrorBoundary>
        <ThrowingChild />
      </AppErrorBoundary>,
    );
    expect(screen.getByText('Something went wrong')).toBeTruthy();
    expect(screen.getByText(/Boom/)).toBeTruthy();
    spy.mockRestore();

    await render(
      <AppErrorBoundary>
        <Text>Healthy Child</Text>
      </AppErrorBoundary>,
    );
    expect(screen.getByText('Healthy Child')).toBeTruthy();
  });
});
