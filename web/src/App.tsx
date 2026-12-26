import { BrowserRouter, Navigate, Route, Routes, useParams } from 'react-router'
import { Layout } from './components/Layout'
import { ToastProvider } from './components/Toast'
import { AuthProvider, RequireAuth } from './lib/auth'
import { BusinessGate } from './lib/business'
import { Appointments } from './pages/Appointments'
import { AuthPage } from './pages/AuthPage'
import { Calendar } from './pages/Calendar'
import { Insights } from './pages/Insights'
import { NotFound } from './pages/NotFound'
import { NewBusiness } from './pages/Onboarding'
import { BookingPage } from './pages/public/BookingPage'
import { ManagePage } from './pages/public/ManagePage'
import { Services } from './pages/Services'
import { Settings } from './pages/Settings'
import { StaffDetail } from './pages/StaffDetail'
import { StaffList } from './pages/StaffList'

/** Short alias: /b/:slug -> /book/:slug (the URL the backend generates). */
function ShortBookingLink() {
  const { slug = '' } = useParams()
  return <Navigate to={`/book/${slug}`} replace />
}

export function App() {
  return (
    <AuthProvider>
      <ToastProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/login" element={<AuthPage mode="login" />} />
            <Route path="/register" element={<AuthPage mode="register" />} />
            {/* public, no login */}
            <Route path="/book/:slug" element={<BookingPage />} />
            <Route path="/b/:slug" element={<ShortBookingLink />} />
            <Route path="/manage/:token" element={<ManagePage />} />
            {/* admin */}
            <Route
              element={
                <RequireAuth>
                  <BusinessGate>
                    <Layout />
                  </BusinessGate>
                </RequireAuth>
              }
            >
              <Route index element={<Calendar />} />
              <Route path="appointments" element={<Appointments />} />
              <Route path="services" element={<Services />} />
              <Route path="staff" element={<StaffList />} />
              <Route path="staff/:id" element={<StaffDetail />} />
              <Route path="insights" element={<Insights />} />
              <Route path="settings" element={<Settings />} />
              <Route path="businesses/new" element={<NewBusiness />} />
            </Route>
            <Route path="*" element={<NotFound />} />
          </Routes>
        </BrowserRouter>
      </ToastProvider>
    </AuthProvider>
  )
}
