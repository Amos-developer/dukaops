import { ArrowRight, BarChart3, Boxes, Check, ChevronRight, CircleCheck, ShieldCheck, Store, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import PublicLayout from '../components/layout/PublicLayout'
import useScrollReveal from '../hooks/useScrollReveal'

const services = [{ icon: Boxes, title: 'Extract', text: 'Bring products, stock levels, and movements together in one dependable workspace.' }, { icon: Store, title: 'Identify', text: 'Quickly find low-stock products, branch gaps, and the next operational action.' }, { icon: BarChart3, title: 'Optimize', text: 'Use clean inventory insights to make confident purchasing and growth decisions.' }, { icon: Users, title: 'Collaborate', text: 'Give your team clear roles and branch access so everyone can work together with confidence.' }]
const plans = [
  { name: 'Free Trial', price: 'Free', period: 'for 7 days', detail: 'Explore the workspace before choosing a plan', items: ['1 branch', 'Up to 50 products', 'Up to 2 team members', 'Inventory and sales tools'] },
  { name: 'Starter', price: 'TSH 10,000', period: '/ month', detail: 'For small businesses getting organized', items: ['1 branch', 'Up to 250 products', 'Up to 3 team members', 'Products, inventory and sales'] },
  { name: 'Growth', price: 'TSH 30,000', period: '/ month', detail: 'For growing teams managing more locations', items: ['Up to 3 branches', 'Up to 1,000 products', 'Up to 10 team members', 'Reports and team access'], featured: true },
  { name: 'Scale', price: 'TSH 60,000', period: '/ month', detail: 'For larger businesses and branch networks', items: ['Up to 10 branches', 'Up to 5,000 products', 'Up to 30 team members', 'Reports and inventory tracking'] },
]

function ProductPreview() { return <div className="landing-preview"><div className="preview-browser"><span /><span /><span /><small>dukaops / overview · Illustrative preview</small></div><div className="preview-body"><div className="preview-heading"><div><small>THURSDAY, OCT 12</small><strong>Inventory dashboard</strong></div><i>Dashboard preview</i></div><div className="preview-report-search" aria-label="Illustrative report search"><BarChart3 size={14}/><span className="preview-search-typing">Stock movement report</span><span className="preview-search-result"><CircleCheck size={12}/> Report ready</span></div><div className="preview-alerts"><div><b>●</b><small>LOW STOCK</small><strong>12 products</strong><span>Review now →</span></div><div><b>●</b><small>BRANCHES</small><strong>4 locations</strong><span>View summary →</span></div><div><b>●</b><small>MOVEMENTS</small><strong>638 this month</strong><span>See activity →</span></div></div><div className="preview-main"><div><h4>Stock movement</h4><div className="preview-chart"><svg className="preview-animated-line" viewBox="0 0 300 100" preserveAspectRatio="none" aria-hidden="true"><path pathLength="1" d="M 0 86 L 32 70 L 64 76 L 100 46 L 136 58 L 171 24 L 204 40 L 238 15 L 267 28 L 300 5"/></svg><i /><i /><i /><i /><i /><i /></div></div><div className="preview-side"><h4>Stock by branch</h4><span><b style={{ width: '82%' }} />Main branch</span><span><b style={{ width: '63%' }} />Westlands</span><span><b style={{ width: '44%' }} />Kilimani</span></div></div></div></div> }

export default function LandingPage() {
  const revealRef = useScrollReveal()

  return <PublicLayout siteClass="landing-layout" mainRef={revealRef}>
    <section className="landing-hero">
      <div className="hero-section">
        <div className="hero-copy" data-scroll-reveal="">
          <div className="hero-kicker"><span className="pulse-dot" /> Inventory operations, made simple</div>
          <h1 className="hero-typewriter" aria-label="Total inventory control for growing businesses.">
            <span aria-hidden="true">{Array.from('Total inventory control for ').map((letter, index) => <span className="hero-type-letter" style={{ '--letter-index': index }} key={index}>{letter}</span>)}</span>
            <em aria-hidden="true">{Array.from('growing businesses.').map((letter, index) => <span className="hero-type-letter" style={{ '--letter-index': index + 28 }} key={index}>{letter}</span>)}<span className="hero-type-cursor">|</span></em>
          </h1>
          <div className="hero-rating"><span>★★★★★</span> Built for daily operations</div>
          <p>Streamline purchasing, simplify inventory management, eliminate costly stockouts, and keep every branch moving—without spreadsheets.</p>
          <div className="hero-actions">
            <Link to="/register" className="public-cta large">Start for free <ArrowRight size={16} /></Link>
            <a href="#services" className="text-link">See how it works <ChevronRight size={16} /></a>
          </div>
          <div className="hero-proof"><span><CircleCheck size={16} /> Tenant-safe by design</span><span><ShieldCheck size={16} /> Clear for every team</span></div>
        </div>
        <div className="hero-dashboard" data-scroll-reveal="" style={{ '--reveal-order': 1 }}><ProductPreview /></div>
      </div>
    </section>

    <section className="services-section" id="services">
      <div className="section-intro" data-scroll-reveal="">
        <p className="eyebrow">WHY DUKAOPS</p>
        <h2>One clear system for the work that matters.</h2>
        <p>From your first product to your next branch, DukaOps keeps your operation visible and ready.</p>
      </div>
      <div className="services-grid">
        {services.map(({ icon: Icon, title, text }, index) => <article className="service-card" data-scroll-reveal="" style={{ '--reveal-order': index }} key={title}>
          <div className="service-icon"><Icon size={20} /></div>
          <h3>{title}</h3>
          <p>{text}</p>
          <Link to="/register">Explore feature <ArrowRight size={14} /></Link>
        </article>)}
      </div>
    </section>

    <section className="pricing-section" id="pricing">
      <div className="section-intro centered" data-scroll-reveal="">
        <p className="eyebrow">SIMPLE PRICING</p>
        <h2>A plan that grows with your operation.</h2>
        <p>Choose the right fit for your team. Plan limits and the 7-day trial are proposed; billing and automatic enforcement are not enabled yet.</p>
      </div>
      <div className="pricing-grid">
        {plans.map((plan, index) => <article className={`pricing-card ${plan.featured ? 'featured' : ''}`} data-scroll-reveal="" style={{ '--reveal-order': index }} key={plan.name}>
          <div className="pricing-card-top"><span>{plan.name}</span>{plan.featured && <i>Most popular</i>}</div>
          <h3>{plan.price}</h3>
          <small className="pricing-period">{plan.period}</small>
          <p>{plan.detail}</p>
          <Link to="/register" className={plan.featured ? 'pricing-button light' : 'pricing-button'}>{plan.name === 'Free Trial' ? 'Start free trial' : 'Get started'} <ArrowRight size={16} /></Link>
          <div className="pricing-divider" />
          {plan.items.map(item => <span className="pricing-item" key={item}><Check size={16} /> {item}</span>)}
        </article>)}
      </div>
    </section>

    <section className="about-section" id="about">
      <div className="about-panel" data-scroll-reveal="">
        <div>
          <p className="eyebrow">BUILT FOR CLARITY</p>
          <h2>Spend less time searching. More time moving forward.</h2>
          <p>DukaOps is designed for teams that need practical inventory control without the complexity of enterprise software.</p>
        </div>
        <div className="about-points">
          <span><Check size={15} /> One source of truth for your inventory</span>
          <span><Check size={15} /> Built around branches and real workflows</span>
          <span><Check size={15} /> Ready for your next stage of growth</span>
        </div>
      </div>
    </section>
  </PublicLayout>
}
