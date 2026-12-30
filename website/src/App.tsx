import { AppShell } from './components/AppShell';
import { ToastContainer } from './components/ToastContainer';
import { AuthScreen } from './features/auth/AuthScreen';
import { FundPage } from './features/fund/FundPage';
import { GoalsPage } from './features/goals/GoalsPage';
import { GroupPage } from './features/group/GroupPage';
import { HabitsPage } from './features/habits/HabitsPage';
import { ManagerConsolePage } from './features/manager/ManagerConsolePage';
import { SuperAdminPage } from './features/manager/SuperAdminPage';
import { TodayPage } from './features/today/TodayPage';
import { AppProvider, useApp } from './state/AppContext';

function GoalFlowRouter() {
  const { authReady, session, isPasswordRecovery, route } = useApp();

  if (!authReady) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center bg-[#F2FAF7] gap-3">
        <div className="w-10 h-10 rounded-full border-4 border-[#DCE9E3] border-t-[#0B6B53] animate-spin" />
        <span className="text-sm font-bold text-[#074E3C]">GoalFlow</span>
      </div>
    );
  }

  if (!session || isPasswordRecovery) {
    return <AuthScreen />;
  }

  return (
    <AppShell>
      {route === 'today' && <TodayPage />}
      {route === 'goals' && <GoalsPage />}
      {route === 'habits' && <HabitsPage />}
      {route === 'group' && <GroupPage />}
      {route === 'fund' && <FundPage />}
      {route === 'manager' && <ManagerConsolePage />}
      {route === 'superadmin' && <SuperAdminPage />}
    </AppShell>
  );
}

export function App() {
  return (
    <AppProvider>
      <GoalFlowRouter />
      <ToastContainer />
    </AppProvider>
  );
}

export default App;
