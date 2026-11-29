import { Outlet } from 'react-router'

import Header from '../components/Header'
import Sidebar from '../components/Sidebar'
import Footer from '../components/Footer'

function MainLayout() {
  return (
    <div className="app">
      <Header />

      <div className="app-body">
        <Sidebar />

        <div className="app-content">
          <main className="app-main">
            <Outlet />
          </main>

          <Footer />
        </div>
      </div>
    </div>
  )
}

export default MainLayout
