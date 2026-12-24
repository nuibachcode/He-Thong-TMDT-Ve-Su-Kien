import { BrowserRouter, Route, Routes } from 'react-router-dom'
import ConfirmProvider from './components/ConfirmProvider'
import Layout from './components/Layout'
import RequireRole from './components/RequireRole'
import ScrollToTop from './components/ScrollToTop'
import { AuthProvider } from './features/auth/auth-context'
import Admin from './pages/Admin'
import Chat from './pages/Chat'
import EventDetail from './pages/EventDetail'
import Events from './pages/Events'
import Home from './pages/Home'
import Login from './pages/Login'
import MyTickets from './pages/MyTickets'
import NotFound from './pages/NotFound'
import Organizer from './pages/Organizer'
import Pay from './pages/Pay'
import Profile from './pages/Profile'
import Register from './pages/Register'
import { TourDetail, Tours } from './pages/Tours'
import VnpayReturn from './pages/VnpayReturn'

export default function App() {
  return (
    <AuthProvider>
      <ConfirmProvider>
      <BrowserRouter>
        <ScrollToTop />
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<Home />} />
            <Route path="events" element={<Events />} />
            <Route path="events/:slug" element={<EventDetail />} />
            <Route path="tours" element={<Tours />} />
            <Route path="tours/:slug" element={<TourDetail />} />
            <Route path="chat" element={<Chat />} />
            <Route path="tickets" element={<RequireRole roles={['CUSTOMER']}><MyTickets /></RequireRole>} />
            <Route path="pay/:code" element={<RequireRole roles={['CUSTOMER']}><Pay /></RequireRole>} />
            <Route path="pay/vnpay-return" element={<VnpayReturn />} />
            <Route path="organizer" element={<RequireRole roles={['ORGANIZER']}><Organizer /></RequireRole>} />
            <Route path="admin" element={<RequireRole roles={['ADMIN']}><Admin /></RequireRole>} />
            <Route path="profile" element={<RequireRole><Profile /></RequireRole>} />
            <Route path="login" element={<Login />} />
            <Route path="register" element={<Register />} />
            <Route path="*" element={<NotFound />} />
          </Route>
        </Routes>
      </BrowserRouter>
      </ConfirmProvider>
    </AuthProvider>
  )
}
