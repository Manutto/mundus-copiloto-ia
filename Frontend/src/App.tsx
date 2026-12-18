import MundusProyectos from './components/mundus/MundusProyectos';

export default function App() {
  return (
    <div className="mundus-app">
      <header className="topbar mundus-topbar">
        <div className="brand">
          <div className="brand-symbol" aria-hidden="true">
            M
          </div>
          <strong>Mundus</strong>
        </div>
      </header>
      <main className="main-scroll">
        <MundusProyectos />
      </main>
    </div>
  );
}
